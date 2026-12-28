package com.lucky.ai.eval;

import com.lucky.ai.domain.AiAgent;
import com.lucky.ai.domain.AiEvalDataset;
import com.lucky.ai.domain.bo.RagAskBo;
import com.lucky.ai.domain.vo.RagAnswer;
import com.lucky.ai.mapper.AiAgentMapper;
import com.lucky.ai.mapper.AiInvocationLogMapper;
import com.lucky.ai.rag.RagService;
import com.lucky.ai.rag.retrieve.RetrievedChunk;
import com.lucky.ai.model.AiModelResolver;
import com.lucky.ai.agent.AgentAssistant;
import com.lucky.ai.agent.AgentRuntime;
import com.lucky.ai.context.ToolExecutionContext;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiCallContextHolder;
import com.lucky.common.ai.model.ChatResult;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.runtime.ChatExecutionHolder;
import dev.langchain4j.service.TokenStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 评测目标调用的流量标记
 * <p>
 * 评测调用仍需按被测目标配置的业务场景选择路由，但调用日志必须打上 eval: 前缀，
 * 才能与生产流量隔离；调用日志按 traceId 汇总成本与 Token 的逻辑保持不变。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class EvalTargetInvokerTest {

    @Mock
    private AiModelResolver modelResolver;
    @Mock
    private AiGateway aiGateway;
    @Mock
    private RagService ragService;
    @Mock
    private AgentRuntime agentRuntime;
    @Mock
    private AiAgentMapper agentMapper;
    @Mock
    private AiInvocationLogMapper logMapper;

    @InjectMocks
    private EvalTargetInvoker invoker;

    @AfterEach
    void clearThreadLocals() {
        ToolExecutionContext.clear();
        AiCallContextHolder.clear();
        ChatExecutionHolder.clear();
    }

    @Test
    @DisplayName("通用对话评测：按原场景解析路由，调用上下文标记 eval: 场景")
    void chatEvalMarksEvalSceneWhileRoutingByOriginalScene() {
        when(modelResolver.resolveChain("chat")).thenReturn(List.of(config()));
        when(aiGateway.chat(anyList(), anyList(), any())).thenReturn(new ChatResult("答案", 10, 5, 100L, "STOP"));
        when(logMapper.sumCostByTraceId(anyString())).thenReturn(new BigDecimal("0.002"));

        EvalAnswer answer = invoker.invoke(dataset("chat", "chat"), "问题");

        assertThat(answer.answer()).isEqualTo("答案");
        assertThat(answer.totalTokens()).isEqualTo(15);
        assertThat(answer.cost()).isEqualByComparingTo("0.002");
        verify(modelResolver).resolveChain("chat");
        ArgumentCaptor<AiCallContext> contextCaptor = ArgumentCaptor.forClass(AiCallContext.class);
        verify(aiGateway).chat(anyList(), anyList(), contextCaptor.capture());
        assertThat(contextCaptor.getValue().scene()).isEqualTo("eval:chat");
        assertThat(contextCaptor.getValue().traceId()).isNotBlank();
    }

    @Test
    @DisplayName("RAG 评测：请求保持业务场景用于路由，调用上下文标记 eval: 场景")
    void ragEvalMarksEvalScene() {
        when(ragService.ask(any(RagAskBo.class), any(AiCallContext.class))).thenReturn(new RagAnswer("答案",
            List.of(new RetrievedChunk(1L, 2L, "产品手册", 3L, "操作说明.md", 0, "内容", 0.9, 0.8, 0.5))));
        when(logMapper.sumTokensByTraceId(anyString())).thenReturn(20L);
        when(logMapper.sumCostByTraceId(anyString())).thenReturn(new BigDecimal("0.003"));

        EvalAnswer answer = invoker.invoke(dataset("rag", "rag"), "问题");

        assertThat(answer.answer()).isEqualTo("答案");
        assertThat(answer.totalTokens()).isEqualTo(20);
        ArgumentCaptor<RagAskBo> requestCaptor = ArgumentCaptor.forClass(RagAskBo.class);
        ArgumentCaptor<AiCallContext> contextCaptor = ArgumentCaptor.forClass(AiCallContext.class);
        verify(ragService).ask(requestCaptor.capture(), contextCaptor.capture());
        assertThat(requestCaptor.getValue().getScene()).isEqualTo("rag");
        assertThat(contextCaptor.getValue().scene()).isEqualTo("eval:rag");
    }

    @Test
    @DisplayName("智能体用例超时：先取消执行再退出上下文，工具停止且后续轮次不再发起请求")
    void agentTimeoutCancelsExecutionAndClearsContext() {
        AiAgent agent = new AiAgent();
        agent.setAgentId(7L);
        agent.setAgentCode("order-agent");
        agent.setScene("chat");
        agent.setSystemPrompt("你是订单助手");
        when(agentMapper.selectById(7L)).thenReturn(agent);
        AgentAssistant assistant = mock(AgentAssistant.class);
        TokenStream stream = mock(TokenStream.class);
        when(agentRuntime.resolve(agent)).thenReturn(assistant);
        when(assistant.stream(anyString(), anyString())).thenReturn(stream);
        when(stream.onPartialResponse(any())).thenReturn(stream);
        when(stream.onCompleteResponse(any())).thenReturn(stream);
        when(stream.onError(any())).thenReturn(stream);
        AtomicReference<ToolExecutionContext.Context> startedToolContext = new AtomicReference<>();
        AtomicReference<AiCallContext> startedCallContext = new AtomicReference<>();
        doAnswer(invocation -> {
            startedToolContext.set(ToolExecutionContext.get());
            startedCallContext.set(AiCallContextHolder.get());
            return null;
        }).when(stream).start();

        EvalTargetInvoker timeoutInvoker = new EvalTargetInvoker(modelResolver, aiGateway, ragService, agentRuntime,
            agentMapper, logMapper) {
            @Override
            protected long agentTimeoutSeconds() {
                return 0;
            }
        };
        AiEvalDataset dataset = dataset("agent", "chat");
        dataset.setAgentId(7L);

        EvalAnswer answer = timeoutInvoker.invoke(dataset, "问题");

        assertThat(answer.error()).contains("智能体执行超时");
        assertThat(startedCallContext.get()).isNotNull();
        assertThat(startedCallContext.get().scene()).isEqualTo("eval:chat");
        assertThat(startedToolContext.get()).isNotNull();
        assertThat(startedToolContext.get().traceId()).isEqualTo(startedCallContext.get().traceId());
        // 超时已发出取消信号：工具执行器与后续轮次模型都会因此停止，不再产生审批单与审计记录
        assertThat(startedToolContext.get().isCancelled()).isTrue();
        assertThat(ToolExecutionContext.get()).isNull();
        assertThat(AiCallContextHolder.get()).isNull();
        assertThat(ChatExecutionHolder.get()).isNull();
    }

    private static AiEvalDataset dataset(String targetType, String scene) {
        AiEvalDataset dataset = new AiEvalDataset();
        dataset.setDatasetId(1L);
        dataset.setTargetType(targetType);
        dataset.setScene(scene);
        return dataset;
    }

    private static ModelConfig config() {
        return new ModelConfig(1L, 2L, "openai", "https://api.example.com/v1", "sk-test",
            "gpt-4o-mini", null, null, Duration.ofSeconds(30), false);
    }

}
