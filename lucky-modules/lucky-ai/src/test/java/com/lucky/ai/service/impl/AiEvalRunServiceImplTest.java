package com.lucky.ai.service.impl;

import com.lucky.ai.domain.AiEvalDataset;
import com.lucky.ai.domain.AiEvalRun;
import com.lucky.ai.enums.EvalRunStatus;
import com.lucky.ai.eval.EvalRunner;
import com.lucky.ai.eval.EvalTaskRegistry;
import com.lucky.ai.mapper.AiEvalCaseMapper;
import com.lucky.ai.mapper.AiEvalDatasetMapper;
import com.lucky.ai.mapper.AiEvalRunMapper;
import com.lucky.ai.support.KbAccessService;
import com.lucky.ai.support.ResourceGrantChecker;
import com.lucky.common.core.exception.ServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskExecutor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 评测批次服务
 * <p>
 * 这里锁三件事：任务提交到评测专用执行器（不是对话用的默认执行器）、
 * 提交失败时不留 running、以及取消与残留回收的收尾路径。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiEvalRunServiceImplTest {

    private static final Long DATASET_ID = 1L;
    private static final Long RUN_ID = 9L;

    @Mock
    private AiEvalRunMapper runMapper;
    @Mock
    private AiEvalDatasetMapper datasetMapper;
    @Mock
    private AiEvalCaseMapper caseMapper;
    @Mock
    private EvalRunner evalRunner;
    @Mock
    private TaskExecutor executor;
    @Mock
    private ResourceGrantChecker resourceGrantChecker;
    @Mock
    private KbAccessService kbAccessService;

    private EvalTaskRegistry registry;

    private AiEvalRunServiceImpl runService;

    @BeforeEach
    void setUp() {
        registry = new EvalTaskRegistry();
        runService = new AiEvalRunServiceImpl(runMapper, datasetMapper, caseMapper, evalRunner, registry, executor,
            resourceGrantChecker, kbAccessService);
    }

    @Test
    @DisplayName("触发评测：批次登记后提交到注入的执行器")
    void triggerSubmitsToDedicatedExecutor() {
        stubTriggerSuccess();

        Long runId = runService.trigger(DATASET_ID);

        assertThat(runId).isEqualTo(RUN_ID);
        assertThat(registry.isActive(RUN_ID)).isTrue();
        verify(executor).execute(any(Runnable.class));
        verify(runMapper, never()).markInterrupted(any(), anyString(), anyString(), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("执行器拒绝任务：批次置为失败并摘牌，不留 running")
    void marksFailedWhenExecutorRejects() {
        stubTriggerSuccess();
        doThrow(new RejectedExecutionException("队列已满")).when(executor).execute(any(Runnable.class));

        assertThatThrownBy(() -> runService.trigger(DATASET_ID))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("提交失败");

        verify(runMapper).markInterrupted(eq(RUN_ID), eq(EvalRunStatus.FAILED.getCode()),
            contains("队列已满"), any(LocalDateTime.class));
        assertThat(registry.isActive(RUN_ID)).isFalse();
    }

    @Test
    @DisplayName("本进程已有批次在跑时拒绝重复触发，不动数据库")
    void rejectsWhenRunIsActive() {
        AiEvalRun active = runningRun(RUN_ID);
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(dataset());
        when(runMapper.selectRunningByDatasetId(DATASET_ID)).thenReturn(List.of(active));
        registry.register(RUN_ID);

        assertThatThrownBy(() -> runService.trigger(DATASET_ID))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("正在执行");

        verify(runMapper, never()).insert(any(AiEvalRun.class));
        verify(executor, never()).execute(any());
    }

    @Test
    @DisplayName("触发前回收残留批次：没有活任务的 running 一律置为失败后放行")
    void reclaimsOrphanBeforeTrigger() {
        AiEvalRun orphan = runningRun(8L);
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(dataset());
        when(runMapper.selectRunningByDatasetId(DATASET_ID)).thenReturn(List.of(orphan));
        when(caseMapper.countEnabledByDatasetId(DATASET_ID)).thenReturn(1L);
        when(runMapper.insert(any(AiEvalRun.class))).thenAnswer(invocation -> {
            ((AiEvalRun) invocation.getArgument(0)).setRunId(RUN_ID);
            return 1;
        });

        runService.trigger(DATASET_ID);

        verify(runMapper).markInterrupted(eq(8L), eq(EvalRunStatus.FAILED.getCode()),
            contains("中断"), any(LocalDateTime.class));
        verify(executor).execute(any(Runnable.class));
    }

    @Test
    @DisplayName("被测智能体未授权：拒绝发起评测，不落批次也不提交任务")
    void rejectsUnauthorizedAgentTarget() {
        AiEvalDataset dataset = dataset();
        dataset.setTargetType("agent");
        dataset.setAgentId(7L);
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(dataset);

        assertThatThrownBy(() -> runService.trigger(DATASET_ID))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("被测智能体");

        verify(runMapper, never()).insert(any(AiEvalRun.class));
        verify(executor, never()).execute(any());
    }

    @Test
    @DisplayName("被测知识库不可用：拒绝发起评测，不能借评测链路绕过知识库授权")
    void rejectsUnauthorizedKbTarget() {
        AiEvalDataset dataset = dataset();
        dataset.setTargetType("rag");
        dataset.setKbId(5L);
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(dataset);

        assertThatThrownBy(() -> runService.trigger(DATASET_ID))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("被测知识库");

        verify(runMapper, never()).insert(any(AiEvalRun.class));
    }

    @Test
    @DisplayName("取消：有活任务时只置标志，由执行线程负责落库")
    void cancelSignalsActiveTask() {
        when(runMapper.selectById(RUN_ID)).thenReturn(runningRun(RUN_ID));
        registry.register(RUN_ID);

        assertThat(runService.cancel(RUN_ID)).isTrue();
        assertThat(registry.isCancelled(RUN_ID)).isTrue();
        verify(runMapper, never()).markInterrupted(any(), anyString(), anyString(), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("取消：没有活任务时直接置为已取消，解除残留封锁")
    void cancelOrphanDirectly() {
        when(runMapper.selectById(RUN_ID)).thenReturn(runningRun(RUN_ID));

        assertThat(runService.cancel(RUN_ID)).isTrue();

        verify(runMapper).markInterrupted(eq(RUN_ID), eq(EvalRunStatus.CANCELLED.getCode()),
            anyString(), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("取消已结束的批次给出可读提示，不改状态")
    void cancelFinishedRun() {
        AiEvalRun finished = runningRun(RUN_ID);
        finished.setStatus(EvalRunStatus.FINISHED.getCode());
        when(runMapper.selectById(RUN_ID)).thenReturn(finished);

        assertThatThrownBy(() -> runService.cancel(RUN_ID))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("已结束");
        verify(runMapper, never()).markInterrupted(any(), anyString(), anyString(), any(LocalDateTime.class));
    }

    private void stubTriggerSuccess() {
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(dataset());
        when(runMapper.selectRunningByDatasetId(DATASET_ID)).thenReturn(List.of());
        when(caseMapper.countEnabledByDatasetId(DATASET_ID)).thenReturn(2L);
        when(runMapper.insert(any(AiEvalRun.class))).thenAnswer(invocation -> {
            ((AiEvalRun) invocation.getArgument(0)).setRunId(RUN_ID);
            return 1;
        });
    }

    private AiEvalDataset dataset() {
        AiEvalDataset dataset = new AiEvalDataset();
        dataset.setDatasetId(DATASET_ID);
        dataset.setDatasetName("订单助手回归集");
        dataset.setTargetType("chat");
        return dataset;
    }

    private AiEvalRun runningRun(Long runId) {
        AiEvalRun run = new AiEvalRun();
        run.setRunId(runId);
        run.setDatasetId(DATASET_ID);
        run.setStatus(EvalRunStatus.RUNNING.getCode());
        return run;
    }

}
