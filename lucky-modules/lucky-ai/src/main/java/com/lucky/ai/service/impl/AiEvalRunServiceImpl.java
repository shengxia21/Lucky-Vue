package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.config.AiEvalExecutorConfig;
import com.lucky.ai.domain.AiEvalDataset;
import com.lucky.ai.domain.AiEvalRun;
import com.lucky.ai.domain.bo.AiEvalRunBo;
import com.lucky.ai.domain.vo.AiEvalRunVo;
import com.lucky.ai.enums.EvalRunStatus;
import com.lucky.ai.enums.EvalTargetType;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.eval.EvalRunner;
import com.lucky.ai.eval.EvalTaskRegistry;
import com.lucky.ai.mapper.AiEvalCaseMapper;
import com.lucky.ai.mapper.AiEvalDatasetMapper;
import com.lucky.ai.mapper.AiEvalRunMapper;
import com.lucky.ai.service.IAiEvalRunService;
import com.lucky.ai.context.AiUserContext;
import com.lucky.ai.knowledge.KbAccessService;
import com.lucky.ai.grant.ResourceGrantChecker;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 评测运行批次服务实现
 * <p>
 * 触发评测时先落一个 running 批次再异步执行，页面可以立刻拿到批次ID去轮询进度，
 * 不必等待整批跑完才响应。
 * <p>
 * 任务提交到 {@link AiEvalExecutorConfig} 定义的独立线程池，而不是 Spring Boot 默认的
 * {@code applicationTaskExecutor}：评测是分钟级批量任务，与智能体对话共用线程池会让
 * 跑批期间的对话请求排队，表现为「点了没反应且没有报错」。
 * <p>
 * 运行态的自愈分三层，缺一层都会留下「永远运行中」的死记录：
 * 1. 提交失败：线程池拒绝时立刻收尾，不留 running；
 * 2. 启动回收：上次进程崩溃留下的 running 在应用启动时统一置为失败；
 * 3. 触发前回收：兜底处理「本进程没有对应任务」的残留，解除数据集封锁。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Service
public class AiEvalRunServiceImpl implements IAiEvalRunService {

    /**
     * 回收残留批次时写入的原因
     */
    private static final String INTERRUPTED_MSG = "执行已中断（进程重启或任务丢失），系统已自动回收，请重新运行";

    private final AiEvalRunMapper runMapper;
    private final AiEvalDatasetMapper datasetMapper;
    private final AiEvalCaseMapper caseMapper;
    private final EvalRunner evalRunner;
    private final EvalTaskRegistry taskRegistry;
    private final TaskExecutor taskExecutor;
    private final ResourceGrantChecker resourceGrantChecker;
    private final KbAccessService kbAccessService;

    public AiEvalRunServiceImpl(AiEvalRunMapper runMapper,
                                AiEvalDatasetMapper datasetMapper,
                                AiEvalCaseMapper caseMapper,
                                EvalRunner evalRunner,
                                EvalTaskRegistry taskRegistry,
                                @Qualifier(AiEvalExecutorConfig.EXECUTOR_BEAN) TaskExecutor taskExecutor,
                                ResourceGrantChecker resourceGrantChecker,
                                KbAccessService kbAccessService) {
        this.runMapper = runMapper;
        this.datasetMapper = datasetMapper;
        this.caseMapper = caseMapper;
        this.evalRunner = evalRunner;
        this.taskRegistry = taskRegistry;
        this.taskExecutor = taskExecutor;
        this.resourceGrantChecker = resourceGrantChecker;
        this.kbAccessService = kbAccessService;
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
        assertTargetUsable(dataset);
        // 先回收再判重：否则上次进程留下的 running 会让这个数据集永久无法触发
        ensureNoActiveRun(datasetId);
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
        // 统一使用触发时抓取的用户快照回填创建人与部门，不依赖自动填充在异步链路里取登录态
        run.setCreateTime(LocalDateTime.now());
        run.setCreateBy(userContext.userId());
        run.setCreateDept(userContext.deptId());
        runMapper.insert(run);

        Long runId = run.getRunId();
        // 先登记再提交：提交成功后执行线程才能看到取消标志，提交失败也能立刻摘牌
        taskRegistry.register(runId);
        try {
            taskExecutor.execute(() -> execute(runId, userContext));
        } catch (RuntimeException e) {
            taskRegistry.unregister(runId);
            runMapper.markInterrupted(runId, EvalRunStatus.FAILED.getCode(),
                "任务提交失败：" + e.getMessage(), LocalDateTime.now());
            log.error("评测任务提交失败 runId={}", runId, e);
            throw new ServiceException("评测任务提交失败，请稍后重试");
        }
        log.info("触发评测 runId={} datasetId={} 用例数={} userId={}",
            runId, datasetId, caseCount, userContext.userId());
        return runId;
    }

    @Override
    public Boolean cancel(Long runId) {
        AiEvalRun run = runMapper.selectById(runId);
        if (run == null) {
            throw new ServiceException("评测批次不存在：" + runId);
        }
        if (!EvalRunStatus.RUNNING.is(run.getStatus())) {
            throw new ServiceException("该批次已结束，无需取消");
        }
        if (taskRegistry.cancel(runId)) {
            // 执行线程会在当前用例跑完后落库，页面刷新即可看到「已取消」
            return true;
        }
        // 没有对应任务，说明是上次进程遗留或任务从未启动，直接收尾即可
        runMapper.markInterrupted(runId, EvalRunStatus.CANCELLED.getCode(),
            "已取消（执行上下文已不存在）", LocalDateTime.now());
        log.warn("取消无执行上下文的批次 runId={}", runId);
        return true;
    }

    @Override
    public int recoverInterrupted() {
        List<AiEvalRun> running = runMapper.selectRunningList();
        if (running.isEmpty()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now();
        int recovered = 0;
        for (AiEvalRun run : running) {
            if (taskRegistry.isActive(run.getRunId())) {
                continue;
            }
            runMapper.markInterrupted(run.getRunId(), EvalRunStatus.FAILED.getCode(), INTERRUPTED_MSG, now);
            recovered++;
        }
        if (recovered > 0) {
            log.warn("回收上次进程遗留的评测批次 {} 个", recovered);
        }
        return recovered;
    }

    /**
     * 校验当前账号能使用被测目标
     * <p>
     * 评测就是替发起人去调用被测的智能体或知识库，与直接对话没有区别。
     * 不校验的话，持有评测权限就能绕过资源授权去用任意智能体，并从明细里读到它的回答。
     * 知识库要同时过可见范围与资源授权两道闸门，所以按「检索时能否看到它」来判。
     *
     * @param dataset 数据集
     */
    private void assertTargetUsable(AiEvalDataset dataset) {
        EvalTargetType type = EvalTargetType.ofNullable(dataset.getTargetType());
        if (type == EvalTargetType.AGENT
            && !resourceGrantChecker.canAccess(ResourceGrantType.AGENT, dataset.getAgentId())) {
            throw new ServiceException("你没有使用该被测智能体的权限，无法发起评测，请联系管理员授权");
        }
        if (type == EvalTargetType.RAG && kbAccessService.visibleKnowledgeBases(dataset.getKbId()).isEmpty()) {
            throw new ServiceException("你没有使用该被测知识库的权限，无法发起评测，请联系管理员授权");
        }
    }

    /**
     * 确保数据集下没有本进程正在执行的批次，顺带回收残留
     *
     * @param datasetId 数据集ID
     */
    private void ensureNoActiveRun(Long datasetId) {
        List<AiEvalRun> running = runMapper.selectRunningByDatasetId(datasetId);
        for (AiEvalRun run : running) {
            if (taskRegistry.isActive(run.getRunId())) {
                throw new ServiceException("该数据集有正在执行的评测，请等待完成或先取消");
            }
            runMapper.markInterrupted(run.getRunId(), EvalRunStatus.FAILED.getCode(),
                INTERRUPTED_MSG, LocalDateTime.now());
            log.warn("回收残留的评测批次 runId={} datasetId={}", run.getRunId(), datasetId);
        }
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
