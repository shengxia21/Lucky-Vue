package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiEvalDataset;
import com.lucky.ai.domain.AiEvalRun;
import com.lucky.ai.domain.bo.AiEvalRunBo;
import com.lucky.ai.domain.vo.AiEvalRunVo;
import com.lucky.ai.enums.EvalRunStatus;
import com.lucky.ai.eval.EvalRunner;
import com.lucky.ai.mapper.AiEvalCaseMapper;
import com.lucky.ai.mapper.AiEvalDatasetMapper;
import com.lucky.ai.mapper.AiEvalRunMapper;
import com.lucky.ai.service.IAiEvalRunService;
import com.lucky.ai.support.AiUserContext;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * AI 评测运行批次服务实现
 * <p>
 * 触发评测时先落一个 running 批次再异步执行，页面可以立刻拿到批次ID去轮询进度，
 * 不必等待整批跑完才响应。
 *
 * @author lucky
 */
@Slf4j
@Service
public class AiEvalRunServiceImpl implements IAiEvalRunService {

    private final AiEvalRunMapper runMapper;
    private final AiEvalDatasetMapper datasetMapper;
    private final AiEvalCaseMapper caseMapper;
    private final EvalRunner evalRunner;
    private final TaskExecutor taskExecutor;

    public AiEvalRunServiceImpl(AiEvalRunMapper runMapper,
                                AiEvalDatasetMapper datasetMapper,
                                AiEvalCaseMapper caseMapper,
                                EvalRunner evalRunner,
                                @Qualifier("applicationTaskExecutor") TaskExecutor taskExecutor) {
        this.runMapper = runMapper;
        this.datasetMapper = datasetMapper;
        this.caseMapper = caseMapper;
        this.evalRunner = evalRunner;
        this.taskExecutor = taskExecutor;
    }

    @Override
    public PageResult<AiEvalRunVo> queryPage(AiEvalRunBo bo, PageQuery pageQuery) {
        Page<AiEvalRunVo> page = runMapper.selectPageRunList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public Long trigger(Long datasetId) {
        AiEvalDataset dataset = datasetMapper.selectById(datasetId);
        if (dataset == null) {
            throw new ServiceException("数据集不存在：" + datasetId);
        }
        if (runMapper.countRunningByDatasetId(datasetId) > 0) {
            throw new ServiceException("该数据集有正在执行的评测，请等待完成后再试");
        }
        long caseCount = caseMapper.countEnabledByDatasetId(datasetId);
        if (caseCount == 0) {
            throw new ServiceException("数据集下没有可用用例，请先添加用例");
        }

        // 登录态只在请求线程有效，先抓取快照再提交异步任务
        AiUserContext userContext = AiUserContext.capture();

        AiEvalRun run = new AiEvalRun();
        run.setDatasetId(datasetId);
        // 快照数据集名称与目标类型，数据集后续改名或改配置不影响历史批次
        run.setDatasetName(dataset.getDatasetName());
        run.setTargetType(dataset.getTargetType());
        run.setTotalCount((int) caseCount);
        run.setPassCount(0);
        run.setFailCount(0);
        run.setStatus(EvalRunStatus.RUNNING.getCode());
        run.setStartTime(LocalDateTime.now());
        run.setCreateTime(LocalDateTime.now());
        run.setCreateBy(userContext.userId());
        run.setCreateDept(userContext.deptId());
        runMapper.insert(run);

        Long runId = run.getRunId();
        taskExecutor.execute(() -> execute(runId, userContext));
        log.info("触发评测 runId={} datasetId={} 用例数={} userId={}",
            runId, datasetId, caseCount, userContext.userId());
        return runId;
    }

    /**
     * 在后台线程执行评测
     * <p>
     * 必须先把用户上下文绑到当前线程：知识库检索按可见范围过滤，
     * 拿不到用户时 {@code KbVisibilityScope} 会按最严格策略处理（不放行任何知识库），
     * 表现为每条用例都失败并报「没有可用的知识库」。
     *
     * @param runId       批次ID
     * @param userContext 请求线程抓取的用户上下文
     */
    private void execute(Long runId, AiUserContext userContext) {
        AiUserContext.set(userContext);
        try {
            evalRunner.execute(runId);
        } finally {
            AiUserContext.clear();
        }
    }

}
