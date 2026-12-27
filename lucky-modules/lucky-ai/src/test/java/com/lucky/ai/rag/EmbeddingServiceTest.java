package com.lucky.ai.rag;

import com.lucky.ai.support.AiModelResolver;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiCallContextHolder;
import com.lucky.common.ai.model.EmbeddingResult;
import com.lucky.common.ai.model.ModelConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 向量化调用的场景标记
 * <p>
 * 检索阶段的向量化复用上游 traceId 与身份，同时必须继承评测标记：
 * 评测知识库问答触发 rag-embedding 调用时，场景应是 eval:rag-embedding，
 * 否则会被当成生产流量计入配额与生产概览统计。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class EmbeddingServiceTest {

    @Mock
    private AiModelResolver modelResolver;
    @Mock
    private AiGateway aiGateway;

    @AfterEach
    void tearDown() {
        AiCallContextHolder.clear();
    }

    @Test
    @DisplayName("生产检索的向量化保持 rag-embedding 场景，复用上游 traceId 与身份")
    void productionEmbeddingUsesRagEmbeddingScene() {
        givenEmbedding();
        AiCallContextHolder.set(AiCallContext.of("trace-1", "rag", 9L, 3L));

        new EmbeddingService(modelResolver, aiGateway).embedAll(2L, List.of("退款怎么申请"));

        AiCallContext context = capturedContext();
        assertThat(context.scene()).isEqualTo("rag-embedding");
        assertThat(context.traceId()).isEqualTo("trace-1");
        assertThat(context.userId()).isEqualTo(9L);
        assertThat(context.deptId()).isEqualTo(3L);
    }

    @Test
    @DisplayName("评测检索的向量化继承 eval: 前缀，场景为 eval:rag-embedding 且保留同一链路")
    void evalEmbeddingInheritsEvalMarker() {
        givenEmbedding();
        AiCallContextHolder.set(AiCallContext.of("trace-eval", "eval:rag", 9L, 3L));

        new EmbeddingService(modelResolver, aiGateway).embedAll(2L, List.of("退款怎么申请"));

        AiCallContext context = capturedContext();
        assertThat(context.scene()).isEqualTo("eval:rag-embedding");
        assertThat(context.traceId()).isEqualTo("trace-eval");
        assertThat(context.userId()).isEqualTo(9L);
        assertThat(context.deptId()).isEqualTo(3L);
    }

    @Test
    @DisplayName("无上游上下文（后台任务）时退化为独立链路，场景仍为生产向量化")
    void backgroundEmbeddingWithoutContext() {
        givenEmbedding();

        new EmbeddingService(modelResolver, aiGateway).embed(2L, "文档内容");

        AiCallContext context = capturedContext();
        assertThat(context.scene()).isEqualTo("rag-embedding");
        assertThat(context.traceId()).isNotBlank();
        assertThat(context.userId()).isNull();
        assertThat(context.deptId()).isNull();
    }

    private void givenEmbedding() {
        when(modelResolver.buildConfig(2L)).thenReturn(new ModelConfig(2L, 1L, "openai",
            "https://api.example.com/v1", "sk-test", "text-embedding-3", null, null, Duration.ofSeconds(30), false));
        when(aiGateway.embedding(any(ModelConfig.class), anyList(), anyInt(), any()))
            .thenReturn(new EmbeddingResult(List.of(new float[]{0.1f, 0.2f}), 3, 10L));
    }

    private AiCallContext capturedContext() {
        ArgumentCaptor<AiCallContext> captor = ArgumentCaptor.forClass(AiCallContext.class);
        verify(aiGateway).embedding(any(ModelConfig.class), anyList(), eq(10), captor.capture());
        return captor.getValue();
    }

}
