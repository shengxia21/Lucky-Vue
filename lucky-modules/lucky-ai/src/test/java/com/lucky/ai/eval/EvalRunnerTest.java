package com.lucky.ai.eval;

import com.lucky.ai.domain.AiEvalCase;
import com.lucky.ai.domain.AiEvalDataset;
import com.lucky.ai.domain.AiEvalResult;
import com.lucky.ai.domain.AiEvalRun;
import com.lucky.ai.enums.EvalRunStatus;
import com.lucky.ai.mapper.AiEvalCaseMapper;
import com.lucky.ai.mapper.AiEvalDatasetMapper;
import com.lucky.ai.mapper.AiEvalResultMapper;
import com.lucky.ai.mapper.AiEvalRunMapper;
import com.lucky.ai.mapper.AiDocumentMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 评测执行器
 * <p>
 * 重点验证「取消」的语义：只在当前用例跑完后停止，已完成用例的明细与统计必须保留，
 * 否则页面会出现「状态已取消但一条明细都没有」或「通过率按计划总数算成 0%」这类误导。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class EvalRunnerTest {

    private static final Long RUN_ID = 9L;
    private static final Long DATASET_ID = 1L;

    @Mock
    private AiEvalRunMapper runMapper;
    @Mock
    private AiEvalDatasetMapper datasetMapper;
    @Mock
    private AiEvalCaseMapper caseMapper;
    @Mock
    private AiEvalResultMapper resultMapper;
    @Mock
    private AiDocumentMapper documentMapper;
    @Mock
    private EvalTargetInvoker targetInvoker;

    private EvalTaskRegistry registry;

    private EvalRunner runner;

    @BeforeEach
    void setUp() {
        registry = new EvalTaskRegistry();
        runner = new EvalRunner(runMapper, datasetMapper, caseMapper, resultMapper, documentMapper,
            targetInvoker, new EvalScorer(), registry);
    }

    @Test
    @DisplayName("正常跑完：状态为已完成，统计覆盖全部用例")
    void finishesAllCases() {
        when(runMapper.selectById(RUN_ID)).thenReturn(runningRun());
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(dataset());
        when(caseMapper.selectEnabledByDatasetId(DATASET_ID)).thenReturn(List.of(evalCase(1L), evalCase(2L)));
        when(targetInvoker.invoke(any(), anyString())).thenReturn(answer("订单已发货"));

        runner.execute(RUN_ID);

        AiEvalRun run = captureUpdatedRun();
        assertThat(run.getStatus()).isEqualTo(EvalRunStatus.FINISHED.getCode());
        assertThat(run.getTotalCount()).isEqualTo(2);
        assertThat(run.getPassCount()).isEqualTo(2);
        assertThat(run.getFailCount()).isZero();
        assertThat(run.getPassRate()).isEqualByComparingTo("100.00");
        assertThat(run.getErrorMsg()).isNull();
        // 没有配置期望文档的用例时，引用命中率应为空而不是 0%——「没有样本」和「一条都没命中」不是一回事
        assertThat(run.getDocCaseCount()).isZero();
        assertThat(run.getDocHitRate()).isNull();
        verify(resultMapper, times(2)).insert(any(AiEvalResult.class));
    }

    @Test
    @DisplayName("引用命中率只统计配置了期望文档的用例，成本按用例累加")
    void aggregatesDocHitRateAndCost() {
        AiEvalCase withDoc = evalCase(1L);
        withDoc.setExpectDocIds("102");
        AiEvalCase anotherWithDoc = evalCase(2L);
        anotherWithDoc.setExpectDocIds("103");
        when(runMapper.selectById(RUN_ID)).thenReturn(runningRun());
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(dataset());
        when(caseMapper.selectEnabledByDatasetId(DATASET_ID)).thenReturn(List.of(withDoc, anotherWithDoc));
        when(targetInvoker.invoke(any(), anyString())).thenReturn(
            answerWithDocs("订单已发货", List.of("102"), "0.002"),
            answerWithDocs("订单已发货", List.of("999"), "0.004"));
        when(documentMapper.selectDocNameMap(any())).thenReturn(Map.of(102L, "员工手册", 103L, "报销制度"));

        runner.execute(RUN_ID);

        AiEvalRun run = captureUpdatedRun();
        assertThat(run.getDocCaseCount()).isEqualTo(2);
        assertThat(run.getDocHitCount()).isEqualTo(1);
        assertThat(run.getDocHitRate()).isEqualByComparingTo("50.00");
        assertThat(run.getTotalCost()).isEqualByComparingTo("0.006");

        // 判定标准随结果留档：用例以后改了期望文档，历史明细仍能还原当时的条件
        ArgumentCaptor<AiEvalResult> resultCaptor = ArgumentCaptor.forClass(AiEvalResult.class);
        verify(resultMapper, times(2)).insert(resultCaptor.capture());
        assertThat(resultCaptor.getAllValues().get(0).getExpectDocIds()).isEqualTo("102");
        assertThat(resultCaptor.getAllValues().get(0).getExpectDocNames()).isEqualTo("员工手册");
        assertThat(resultCaptor.getAllValues().get(1).getExpectDocNames()).isEqualTo("报销制度");
    }

    @Test
    @DisplayName("执行中被取消：当前用例跑完后停止，已完成部分保留且通过率按已执行数计算")
    void stopsAfterCurrentCaseWhenCancelled() {
        registry.register(RUN_ID);
        when(runMapper.selectById(RUN_ID)).thenReturn(runningRun());
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(dataset());
        when(caseMapper.selectEnabledByDatasetId(DATASET_ID)).thenReturn(List.of(evalCase(1L), evalCase(2L)));
        // 第一条用例执行期间收到取消信号，模拟用户在跑批中途点取消
        when(targetInvoker.invoke(any(), anyString())).thenAnswer(invocation -> {
            registry.cancel(RUN_ID);
            return answer("订单已发货");
        });

        runner.execute(RUN_ID);

        AiEvalRun run = captureUpdatedRun();
        assertThat(run.getStatus()).isEqualTo(EvalRunStatus.CANCELLED.getCode());
        assertThat(run.getTotalCount()).isEqualTo(2);
        assertThat(run.getPassCount()).isEqualTo(1);
        assertThat(run.getFailCount()).isZero();
        assertThat(run.getPassRate()).isEqualByComparingTo("100.00");
        assertThat(run.getErrorMsg()).contains("1 / 2");
        verify(resultMapper, times(1)).insert(any(AiEvalResult.class));
        assertThat(registry.isActive(RUN_ID)).isFalse();
    }

    @Test
    @DisplayName("开始前已被取消：一条用例都不执行，通过率为 0 而不是按计划总数算")
    void cancelsBeforeFirstCase() {
        registry.register(RUN_ID);
        registry.cancel(RUN_ID);
        when(runMapper.selectById(RUN_ID)).thenReturn(runningRun());
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(dataset());
        when(caseMapper.selectEnabledByDatasetId(DATASET_ID)).thenReturn(List.of(evalCase(1L), evalCase(2L)));

        runner.execute(RUN_ID);

        AiEvalRun run = captureUpdatedRun();
        assertThat(run.getStatus()).isEqualTo(EvalRunStatus.CANCELLED.getCode());
        assertThat(run.getPassRate()).isEqualByComparingTo("0");
        assertThat(run.getFailCount()).isZero();
        assertThat(run.getErrorMsg()).contains("0 / 2");
        verify(targetInvoker, never()).invoke(any(), anyString());
        verify(resultMapper, never()).insert(any(AiEvalResult.class));
    }

    @Test
    @DisplayName("用例加载失败：批次置为执行失败，并摘掉登记")
    void marksFailedWhenDatasetMissing() {
        registry.register(RUN_ID);
        when(runMapper.selectById(RUN_ID)).thenReturn(runningRun());
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(null);

        runner.execute(RUN_ID);

        AiEvalRun run = captureUpdatedRun();
        assertThat(run.getStatus()).isEqualTo(EvalRunStatus.FAILED.getCode());
        assertThat(run.getErrorMsg()).contains("数据集不存在");
        assertThat(registry.isActive(RUN_ID)).isFalse();
    }

    @Test
    @DisplayName("单条用例异常：写入失败明细后继续执行后续用例，批次仍完成且统计不归零")
    void continuesAfterSingleCaseFailure() {
        AiEvalCase broken = evalCase(1L);
        broken.setQuestion("坏问题");
        AiEvalCase normal = evalCase(2L);
        when(runMapper.selectById(RUN_ID)).thenReturn(runningRun());
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(dataset());
        when(caseMapper.selectEnabledByDatasetId(DATASET_ID)).thenReturn(List.of(broken, normal));
        when(targetInvoker.invoke(any(), eq("坏问题"))).thenThrow(new IllegalStateException("目标调用异常"));
        when(targetInvoker.invoke(any(), eq("订单到哪了"))).thenReturn(answer("订单已发货"));

        runner.execute(RUN_ID);

        AiEvalRun run = captureUpdatedRun();
        assertThat(run.getStatus()).isEqualTo(EvalRunStatus.FINISHED.getCode());
        assertThat(run.getTotalCount()).isEqualTo(2);
        assertThat(run.getPassCount()).isEqualTo(1);
        assertThat(run.getFailCount()).isEqualTo(1);
        assertThat(run.getPassRate()).isEqualByComparingTo("50.00");
        ArgumentCaptor<AiEvalResult> resultCaptor = ArgumentCaptor.forClass(AiEvalResult.class);
        verify(resultMapper, times(2)).insert(resultCaptor.capture());
        assertThat(resultCaptor.getAllValues().get(0).getPassed()).isEqualTo("0");
        assertThat(resultCaptor.getAllValues().get(0).getErrorMsg()).contains("目标调用异常");
        assertThat(resultCaptor.getAllValues().get(1).getPassed()).isEqualTo("1");
    }

    @Test
    @DisplayName("单条明细落库异常：回退写失败明细并继续，后续用例正常入库")
    void continuesWhenResultInsertFailsForOneCase() {
        when(runMapper.selectById(RUN_ID)).thenReturn(runningRun());
        when(datasetMapper.selectById(DATASET_ID)).thenReturn(dataset());
        when(caseMapper.selectEnabledByDatasetId(DATASET_ID)).thenReturn(List.of(evalCase(1L), evalCase(2L)));
        when(targetInvoker.invoke(any(), anyString())).thenReturn(answer("订单已发货"));
        // 第一条用例正常落库时抛错，回退写失败明细与第二条用例落库恢复正常
        when(resultMapper.insert(any(AiEvalResult.class)))
            .thenThrow(new RuntimeException("数据库写入异常"))
            .thenReturn(1)
            .thenReturn(1);

        runner.execute(RUN_ID);

        AiEvalRun run = captureUpdatedRun();
        assertThat(run.getStatus()).isEqualTo(EvalRunStatus.FINISHED.getCode());
        assertThat(run.getTotalCount()).isEqualTo(2);
        assertThat(run.getPassCount()).isEqualTo(1);
        assertThat(run.getFailCount()).isEqualTo(1);
        verify(resultMapper, times(3)).insert(any(AiEvalResult.class));
    }

    private AiEvalRun captureUpdatedRun() {
        ArgumentCaptor<AiEvalRun> captor = ArgumentCaptor.forClass(AiEvalRun.class);
        verify(runMapper, atLeastOnce()).updateById(captor.capture());
        return captor.getValue();
    }

    private AiEvalRun runningRun() {
        AiEvalRun run = new AiEvalRun();
        run.setRunId(RUN_ID);
        run.setDatasetId(DATASET_ID);
        run.setStatus(EvalRunStatus.RUNNING.getCode());
        return run;
    }

    private AiEvalDataset dataset() {
        AiEvalDataset dataset = new AiEvalDataset();
        dataset.setDatasetId(DATASET_ID);
        dataset.setTargetType("chat");
        return dataset;
    }

    private AiEvalCase evalCase(Long caseId) {
        AiEvalCase evalCase = new AiEvalCase();
        evalCase.setCaseId(caseId);
        evalCase.setQuestion("订单到哪了");
        return evalCase;
    }

    private EvalAnswer answer(String text) {
        return new EvalAnswer(text, List.of(), List.of(), 10, BigDecimal.ZERO, null);
    }

    private EvalAnswer answerWithDocs(String text, List<String> docIds, String cost) {
        return new EvalAnswer(text, docIds, List.of("员工手册"), 10, new BigDecimal(cost), null);
    }

}
