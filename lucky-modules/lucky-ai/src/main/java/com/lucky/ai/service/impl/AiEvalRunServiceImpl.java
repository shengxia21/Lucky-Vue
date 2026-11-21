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
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.satoken.utils.LoginHelper;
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
        run.setCreateBy(currentUserId());
        runMapper.insert(run);

        Long runId = run.getRunId();
        taskExecutor.execute(() -> evalRunner.execute(runId));
        log.info("触发评测 runId={} datasetId={} 用例数={}", runId, datasetId, caseCount);
        return runId;
    }

    /**
     * 取当前登录用户ID，供后台线程之外的触发入口写入创建人
     * <p>
     * 异步线程内没有登录上下文，因此只在此处取一次。
     */
    private Long currentUserId() {
        try {
            return LoginHelper.getUserId();
        } catch (Exception e) {
            return null;
        }
    }

}
