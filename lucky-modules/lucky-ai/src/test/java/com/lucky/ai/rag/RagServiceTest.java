package com.lucky.ai.rag;

import com.lucky.ai.domain.bo.RagAskBo;
import com.lucky.ai.domain.vo.RagAnswer;
import com.lucky.ai.rag.retrieve.HybridRetriever;
import com.lucky.ai.rag.retrieve.RetrievedChunk;
import com.lucky.ai.model.AiModelResolver;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.ChatResult;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.runtime.ChatExecution;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * RAG 流式问答的取消链路
 * <p>
 * 与通用对话同一口径：SSE 超时、连接异常、推送失败都要取消执行句柄，
 * 避免客户端已经断开后服务端还在继续请求模型与降级。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class RagServiceTest {

    @Mock
    private HybridRetriever hybridRetriever;
    @Mock
    private AiModelResolver modelResolver;
    @Mock
    private AiGateway aiGateway;

    @InjectMocks
    private RagService ragService;

    @Test
    @DisplayName("RAG：SSE 超时触发取消句柄，执行不再继续")
    void streamTimeoutCancelsExecution() {
        givenRetrieved();
        AtomicReference<Runnable> timeoutCallback = new AtomicReference<>();
        AtomicReference<ChatExecution> executionRef = new AtomicReference<>();
        try (MockedConstruction<SseEmitter> mocked = mockConstruction(SseEmitter.class, (emitter, context) ->
            doAnswer(inv -> {
                timeoutCallback.set(inv.getArgument(0));
                return null;
            }).when(emitter).onTimeout(any(Runnable.class)))) {
            doStream(inv -> {
                ChatExecution execution = inv.getArgument(6);
                executionRef.set(execution);
                timeoutCallback.get().run();
            });

            SseEmitter emitter = ragService.stream(ragRequest());
            assertThat(mocked.constructed()).containsExactly(emitter);
            verify(emitter).complete();
        }
        assertThat(executionRef.get()).isNotNull();
        assertThat(executionRef.get().isCancelled()).isTrue();
    }

    @Test
    @DisplayName("RAG：SSE 推送失败（客户端断开）立即取消执行")
    void streamSendFailureCancelsExecution() {
        givenRetrieved();
        AtomicReference<ChatExecution> executionRef = new AtomicReference<>();
        try (MockedConstruction<SseEmitter> mocked = mockConstruction(SseEmitter.class, (emitter, context) -> {
            try {
                // 引用事件推送失败，模拟客户端已断开
                doThrow(new IOException("broken pipe")).when(emitter).send(any(SseEmitter.SseEventBuilder.class));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        })) {
            doStream(inv -> executionRef.set(inv.getArgument(6)));

            ragService.stream(ragRequest());
            assertThat(mocked.constructed()).hasSize(1);
            assertThat(executionRef.get()).isNotNull();
            assertThat(executionRef.get().isCancelled()).isTrue();
        }
    }

    @Test
    @DisplayName("RAG：连接异常（客户端中止）立即取消执行")
    void streamClientErrorCancelsExecution() {
        givenRetrieved();
        AtomicReference<Consumer<Throwable>> errorCallback = new AtomicReference<>();
        AtomicReference<ChatExecution> executionRef = new AtomicReference<>();
        try (MockedConstruction<SseEmitter> mocked = mockConstruction(SseEmitter.class, (emitter, context) ->
            doAnswer(inv -> {
                errorCallback.set(inv.getArgument(0));
                return null;
            }).when(emitter).onError(any()))) {
            doStream(inv -> {
                executionRef.set(inv.getArgument(6));
                errorCallback.get().accept(new IOException("client aborted"));
            });

            ragService.stream(ragRequest());
            assertThat(executionRef.get()).isNotNull();
            assertThat(executionRef.get().isCancelled()).isTrue();
        }
    }

    @Test
    @DisplayName("评测问答：带 eval: 前缀的场景按原业务场景解析路由，调用上下文保留评测标记")
    void evalAskResolvesRouteByOriginalScene() {
        when(hybridRetriever.retrieveVisible(eq("退款怎么申请"), eq(5), nullable(Long.class))).thenReturn(List.of(new RetrievedChunk(
            1L, 2L, "产品手册", 3L, "操作说明.md", 0, "退款需在七日内申请", 0.9, 0.8, 0.5)));
        when(modelResolver.resolveChain("rag")).thenReturn(List.of(config()));
        when(aiGateway.chat(anyList(), anyList(), any())).thenReturn(new ChatResult("答案", 10, 5, 100L, "STOP"));
        AiCallContext evalContext = AiCallContext.of("trace-eval", "eval:rag", 9L, 3L);

        RagAnswer answer = ragService.ask(ragRequest(), evalContext);

        verify(modelResolver).resolveChain("rag");
        ArgumentCaptor<AiCallContext> contextCaptor = ArgumentCaptor.forClass(AiCallContext.class);
        verify(aiGateway).chat(anyList(), anyList(), contextCaptor.capture());
        assertThat(contextCaptor.getValue().scene()).isEqualTo("eval:rag");
        assertThat(answer.answer()).isEqualTo("答案");
    }

    @Test
    @DisplayName("RAG：生成失败且异常没有 message 时仍下发 error 事件并结束连接")
    void streamErrorWithoutMessageStillSendsErrorEvent() throws Exception {
        givenRetrieved();
        ArgumentCaptor<SseEmitter.SseEventBuilder> events = ArgumentCaptor.forClass(SseEmitter.SseEventBuilder.class);
        try (MockedConstruction<SseEmitter> mocked = mockConstruction(SseEmitter.class)) {
            doStream(inv -> {
                Consumer<Throwable> onError = inv.getArgument(5);
                onError.accept(new IllegalStateException((String) null));
            });

            SseEmitter emitter = ragService.stream(ragRequest());
            verify(emitter, atLeastOnce()).send(events.capture());
            assertThat(events.getAllValues()).anyMatch(builder -> eventContains(builder, "error", "执行失败"));
            verify(emitter).complete();
        }
    }

    private static boolean eventContains(SseEmitter.SseEventBuilder builder, String eventName, String message) {
        List<Object> parts = builder.build().stream()
            .map(ResponseBodyEmitter.DataWithMediaType::getData)
            .toList();
        boolean hasEvent = parts.stream()
            .filter(CharSequence.class::isInstance)
            .map(Object::toString)
            .anyMatch(text -> text.contains("event:" + eventName));
        boolean hasMessage = parts.stream()
            .anyMatch(part -> part instanceof Map<?, ?> map && message.equals(map.get("message")));
        return hasEvent && hasMessage;
    }

    private void givenRetrieved() {
        when(hybridRetriever.retrieveVisible(anyString(), anyInt(), nullable(Long.class))).thenReturn(List.of(new RetrievedChunk(
            1L, 2L, "产品手册", 3L, "操作说明.md", 0, "退款需在七日内申请", 0.9, 0.8, 0.5)));
        when(modelResolver.resolveChain(any())).thenReturn(List.of(config()));
    }

    private void doStream(Consumer<InvocationOnMock> scenario) {
        doAnswer(invocation -> {
            scenario.accept(invocation);
            return null;
        }).when(aiGateway).stream(anyList(), anyList(), any(), any(), any(), any(), any());
    }

    private static RagAskBo ragRequest() {
        RagAskBo request = new RagAskBo();
        request.setQuestion("退款怎么申请");
        return request;
    }

    private static ModelConfig config() {
        return new ModelConfig(1L, 2L, "openai", "https://api.example.com/v1", "sk-test",
            "gpt-4o-mini", null, null, Duration.ofSeconds(30), false);
    }

}
