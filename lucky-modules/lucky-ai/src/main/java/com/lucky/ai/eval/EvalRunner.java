package com.lucky.ai.eval;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.lucky.ai.constant.EvalLimits;
import com.lucky.ai.domain.AiEvalCase;
import com.lucky.ai.domain.AiEvalDataset;
import com.lucky.ai.domain.AiEvalResult;
import com.lucky.ai.domain.AiEvalRun;
import com.lucky.ai.enums.EvalRunStatus;
import com.lucky.ai.mapper.AiEvalCaseMapper;
import com.lucky.ai.mapper.AiEvalDatasetMapper;
import com.lucky.ai.mapper.AiEvalResultMapper;
import com.lucky.ai.mapper.AiEvalRunMapper;
import com.lucky.ai.support.EvalExecutionMarker;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 评测执行器
 * <p>
 * 逐条跑用例：调用被测目标 → 评分 → 落明细，全部结束后回写批次统计。
 * 单条失败不影响整批，只有数据集或用例加载失败才把整批标记为失败。
 *
 * @author lucky
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EvalRunner {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final AiEvalRunMapper runMapper;
    private final AiEvalDatasetMapper datasetMapper;
    private final AiEvalCaseMapper caseMapper;
    private final AiEvalResultMapper resultMapper;
    private final EvalTargetInvoker targetInvoker;
    private final EvalScorer evalScorer;
    private final EvalTaskRegistry taskRegistry;

    /**
     * 执行一个评测批次
     * <p>
     * 每条用例执行前检查一次取消标志：取消只在本条用例跑完后生效，
     * 避免把一条用例断在半路、留下与统计对不上的明细。
     *
     * @param runId 批次ID
     */
    public void execute(Long runId) {
        AiEvalRun run = runMapper.selectById(runId);
        if (run == null) {
            log.warn("评测批次不存在，跳过执行：{}", runId);
            return;
        }
        try {
            AiEvalDataset dataset = datasetMapper.selectById(run.getDatasetId());
            if (dataset == null) {
                throw new ServiceException("数据集不存在：" + run.getDatasetId());
            }
            List<AiEvalCase> cases = caseMapper.selectEnabledByDatasetId(dataset.getDatasetId());
            if (cases.isEmpty()) {
                throw new ServiceException("数据集下没有可用用例");
            }

            int executed = 0;
            int passCount = 0;
            long totalLatency = 0;
            long totalTokens = 0;
            BigDecimal totalCost = BigDecimal.ZERO;
            // 引用命中率的分母只算「配置了期望文档」的用例，否则没有期望文档的用例会把命中率稀释成无意义的值
            int docCaseCount = 0;
            int docHitCount = 0;
            boolean cancelled = false;
            for (AiEvalCase evalCase : cases) {
                if (taskRegistry.isCancelled(runId)) {
                    cancelled = true;
                    break;
                }
                long startAt = System.currentTimeMillis();
                EvalAnswer answer;
                // 评测期间屏蔽人工审批，避免往审批中心堆积无人处理的单据
                EvalExecutionMarker.mark();
                try {
                    answer = targetInvoker.invoke(dataset, evalCase.getQuestion());
                } finally {
                    EvalExecutionMarker.clear();
                }
                long latency = System.currentTimeMillis() - startAt;
                EvalScore score = evalScorer.score(evalCase, answer);
                saveResult(runId, evalCase, answer, score, latency);
                executed++;
                if (score.passed()) {
                    passCount++;
                }
                if (StringUtils.isNotBlank(evalCase.getExpectDocIds())) {
                    docCaseCount++;
                    if (!score.hitDocIds().isEmpty()) {
                        docHitCount++;
                    }
                }
                totalLatency += latency;
                totalTokens += answer.totalTokens();
                totalCost = totalCost.add(answer.cost() == null ? BigDecimal.ZERO : answer.cost());
            }

            run.setTotalCount(cases.size());
            run.setPassCount(passCount);
            run.setFailCount(executed - passCount);
            // 通过率按「已执行」算：取消后分母不该再是计划总数，否则会显示成 0%
            run.setPassRate(executed == 0 ? BigDecimal.ZERO : rateOf(passCount, executed));
            run.setAvgLatencyMs(executed == 0 ? 0L : totalLatency / executed);
            run.setTotalTokens(totalTokens);
            run.setTotalCost(totalCost);
            run.setDocCaseCount(docCaseCount);
            run.setDocHitCount(docHitCount);
            run.setDocHitRate(docCaseCount == 0 ? null : rateOf(docHitCount, docCaseCount));
            run.setStatus(cancelled ? EvalRunStatus.CANCELLED.getCode() : EvalRunStatus.FINISHED.getCode());
            if (cancelled) {
                run.setErrorMsg("已取消，执行 " + executed + " / " + cases.size() + " 条用例");
            }
            run.setEndTime(LocalDateTime.now());
            runMapper.updateById(run);
            if (cancelled) {
                log.info("评测已取消 runId={} 执行 {}/{}", runId, executed, cases.size());
            } else {
                log.info("评测完成 runId={} 通过 {}/{}{}", runId, passCount, cases.size(),
                    docCaseCount == 0 ? "" : "，引用命中 " + docHitCount + "/" + docCaseCount);
            }
        } catch (Exception e) {
            log.error("评测执行失败 runId={}", runId, e);
            run.setStatus(EvalRunStatus.FAILED.getCode());
            run.setErrorMsg(truncate(e.getMessage(), EvalLimits.ERROR_MAX_LENGTH));
            run.setEndTime(LocalDateTime.now());
            runMapper.updateById(run);
        } finally {
            // 无论成功、取消还是异常都要摘牌，否则该批次会一直被判为「正在执行」
            taskRegistry.unregister(runId);
        }
    }

    /**
     * 百分比通过率
     */
    private BigDecimal rateOf(int passed, int total) {
        return HUNDRED.multiply(BigDecimal.valueOf(passed))
            .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
    }

    private void saveResult(Long runId, AiEvalCase evalCase, EvalAnswer answer, EvalScore score, long latency) {
        AiEvalResult result = new AiEvalResult();
        result.setResultId(IdWorker.getId());
        result.setRunId(runId);
        result.setCaseId(evalCase.getCaseId());
        result.setQuestion(evalCase.getQuestion());
        result.setAnswer(truncate(answer.answer(), EvalLimits.ANSWER_MAX_LENGTH));
        result.setReferencesInfo(buildReferences(answer));
        result.setPassed(score.passed() ? "1" : "0");
        result.setScore(score.score());
        result.setHitKeywords(joinLimited(score.hitKeywords()));
        result.setMissKeywords(joinLimited(score.missKeywords()));
        result.setForbidHits(joinLimited(score.forbidHits()));
        result.setHitDocIds(joinLimited(score.hitDocIds()));
        result.setLatencyMs(latency);
        result.setTotalTokens(answer.totalTokens());
        result.setCost(answer.cost() == null ? BigDecimal.ZERO : answer.cost());
        result.setErrorMsg(truncate(answer.error(), EvalLimits.ERROR_MAX_LENGTH));
        result.setCreateTime(LocalDateTime.now());
        resultMapper.insert(result);
    }

    private String buildReferences(EvalAnswer answer) {
        if (answer.docNames() == null || answer.docNames().isEmpty()) {
            return null;
        }
        return truncate(String.join("、", answer.docNames()), EvalLimits.REFERENCES_MAX_LENGTH);
    }

    private String joinLimited(List<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        return truncate(String.join(EvalLimits.KEYWORD_SEPARATOR, values), EvalLimits.KEYWORD_FIELD_MAX_LENGTH);
    }

    private String truncate(String value, int maxLength) {
        if (StringUtils.isBlank(value)) {
            return value;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

}
