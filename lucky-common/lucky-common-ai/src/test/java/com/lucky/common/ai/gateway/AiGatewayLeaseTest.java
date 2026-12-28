package com.lucky.common.ai.gateway;

import com.lucky.common.ai.exception.AiException;
import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.runtime.ChatExecution;
import com.lucky.common.ai.spi.AiCallGuard;
import com.lucky.common.core.exception.ServiceException;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 调用守卫的成对回调
 * <p>
 * 守卫在调用前获取的资源（如配额预扣）必须在调用结束时收尾：
 * 成功回执 true，失败/取消回执 false，且在异常路径与降级路径下都不能遗漏或重复回调。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiGatewayLeaseTest {

    private static final AiCallContext CONTEXT = AiCallContext.of("trace-1", "chat", 9L, 3L);

    @Mock
    private ChatModelFactory factory;

    @Test
    @DisplayName("chat 成功：调用守卫的 afterCall 收到成功回执")
    void chatFinishesLeaseWithSuccess() {
        RecordingGuard guard = new RecordingGuard();
        ChatModel model = mock(ChatModel.class);
        when(model.chat(any(ChatRequest.class)))
            .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("ok")).build());
        when(factory.chat(any())).thenReturn(model);
        AiGateway gateway = new AiGateway(factory, List.of(), List.of(guard));

        gateway.chat(List.of(config(1L)), List.of(UserMessage.from("你好")), CONTEXT);

        assertThat(guard.results).containsExactly(true);
    }

    @Test
    @DisplayName("守卫链中途拒绝：此前已获取资源的守卫收到失败回执，拒绝的守卫不回调")
    void partialGuardFailureReleasesAcquiredGuards() {
        RecordingGuard first = new RecordingGuard();
        AiCallGuard denied = context -> {
            throw new ServiceException("Token 配额已用完");
        };
        AiGateway gateway = new AiGateway(factory, List.of(), List.of(first, denied));

        assertThatThrownBy(() -> gateway.chat(List.of(config(1L)), List.of(UserMessage.from("你好")), CONTEXT))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("配额");

        assertThat(first.results).containsExactly(false);
        verify(factory, never()).chat(any());
    }

    @Test
    @DisplayName("流式调用完成：afterCall 收到成功回执且只调用一次")
    void streamFinishesLeaseOnceOnCompletion() {
        RecordingGuard guard = new RecordingGuard();
        AtomicReference<StreamingChatResponseHandler> handler = givenStreamingModel();
        AiGateway gateway = new AiGateway(factory, List.of(), List.of(guard));

        gateway.stream(List.of(config(1L)), List.of(UserMessage.from("你好")), CONTEXT,
            token -> {
            }, () -> {
            }, error -> {
            });

        handler.get().onPartialResponse("hi");
        handler.get().onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from("hi")).build());

        assertThat(guard.results).containsExactly(true);
    }

    @Test
    @DisplayName("流式调用最终失败：afterCall 收到失败回执")
    void streamFinishesLeaseWithFailureOnError() {
        RecordingGuard guard = new RecordingGuard();
        AtomicReference<StreamingChatResponseHandler> handler = givenStreamingModel();
        AiGateway gateway = new AiGateway(factory, List.of(), List.of(guard));
        AtomicReference<Throwable> error = new AtomicReference<>();

        gateway.stream(List.of(config(1L)), List.of(UserMessage.from("你好")), CONTEXT,
            token -> {
            }, () -> {
            }, error::set);

        handler.get().onError(new RuntimeException("connection reset"));

        assertThat(error.get()).hasMessageContaining("connection reset");
        assertThat(guard.results).containsExactly(false);
    }

    @Test
    @DisplayName("流式调用取消：模型回调异常时也释放守卫资源")
    void streamReleasesLeaseWhenCancelled() {
        RecordingGuard guard = new RecordingGuard();
        AtomicReference<StreamingChatResponseHandler> handler = givenStreamingModel();
        AiGateway gateway = new AiGateway(factory, List.of(), List.of(guard));
        ChatExecution execution = new ChatExecution();

        gateway.stream(List.of(config(1L)), List.of(UserMessage.from("你好")), CONTEXT,
            token -> {
            }, () -> {
            }, error -> {
            }, execution);
        execution.cancel();
        handler.get().onError(new RuntimeException("cancelled"));

        assertThat(guard.results).containsExactly(false);
    }

    @Test
    @DisplayName("开始前已取消：不触发守卫获取与收尾")
    void cancelledBeforeStartNeverAcquiresGuard() {
        RecordingGuard guard = new RecordingGuard();
        AiGateway gateway = new AiGateway(factory, List.of(), List.of(guard));
        ChatExecution execution = new ChatExecution();
        execution.cancel();

        gateway.stream(List.of(config(1L)), List.of(UserMessage.from("你好")), CONTEXT,
            token -> {
            }, () -> {
            }, error -> {
            }, execution);

        assertThat(guard.results).isEmpty();
    }

    @Test
    @DisplayName("embedding 模型构建失败：守卫租约仍释放且只回调一次")
    void embeddingReleasesLeaseWhenModelBuildFails() {
        RecordingGuard guard = new RecordingGuard();
        when(factory.embedding(any())).thenThrow(new IllegalStateException("无法构建模型"));
        AiGateway gateway = new AiGateway(factory, List.of(), List.of(guard));

        assertThatThrownBy(() -> gateway.embedding(config(1L), List.of("文本"), 1, CONTEXT))
            .isInstanceOf(AiException.class)
            .hasMessageContaining("无法构建模型");

        assertThat(guard.results).containsExactly(false);
    }

    private AtomicReference<StreamingChatResponseHandler> givenStreamingModel() {
        StreamingChatModel model = mock(StreamingChatModel.class);
        when(factory.streaming(any())).thenReturn(model);
        AtomicReference<StreamingChatResponseHandler> handler = new AtomicReference<>();
        doAnswer(invocation -> {
            handler.set(invocation.getArgument(1));
            return null;
        }).when(model).chat(any(ChatRequest.class), any(StreamingChatResponseHandler.class));
        return handler;
    }

    private static ModelConfig config(Long modelId) {
        return new ModelConfig(modelId, 2L, "openai", "https://api.example.com/v1", "sk-test",
            "gpt-4o-mini", null, null, Duration.ofSeconds(30), false);
    }

    private static final class RecordingGuard implements AiCallGuard {

        private final List<Boolean> results = new CopyOnWriteArrayList<>();

        @Override
        public void beforeCall(AiCallContext context) {
        }

        @Override
        public void afterCall(AiCallContext context, boolean success) {
            results.add(success);
        }

    }

}
