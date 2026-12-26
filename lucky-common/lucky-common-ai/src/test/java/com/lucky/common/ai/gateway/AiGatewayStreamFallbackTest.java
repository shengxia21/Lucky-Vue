package com.lucky.common.ai.gateway;

import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiUsage;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.spi.AiCallGuard;
import com.lucky.common.ai.spi.AiUsageSink;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 流式降级对同步异常的接管
 * <p>
 * 模型构建失败、同步调用抛错与异步 onError 走同一套降级路径：
 * 尚未输出内容时切换下一个模型；全部失败时最终回调业务 onError；已输出内容后失败不再切换。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiGatewayStreamFallbackTest {

    private static final AiCallContext CONTEXT = AiCallContext.of("trace-1", "chat", 9L, 3L);
    private static final ModelConfig PRIMARY = config(1L, "primary-model");
    private static final ModelConfig BACKUP = config(2L, "backup-model");

    @Mock
    private ChatModelFactory factory;

    @Test
    @DisplayName("模型构建同步失败：自动降级到下一模型并完成输出，调用日志记录失败与成功两条")
    void fallsBackWhenStreamingModelConstructionFails() {
        when(factory.streaming(PRIMARY)).thenThrow(new RuntimeException("unsupported model"));
        StreamingChatModel backup = mock(StreamingChatModel.class);
        when(factory.streaming(BACKUP)).thenReturn(backup);
        AtomicReference<StreamingChatResponseHandler> handler = captureHandler(backup);
        List<AiUsage> usages = new CopyOnWriteArrayList<>();
        List<String> tokens = new ArrayList<>();
        AtomicBoolean completed = new AtomicBoolean(false);
        AtomicReference<Throwable> error = new AtomicReference<>();
        AiGateway gateway = new AiGateway(factory, List.of((AiUsageSink) usages::add), List.of());

        gateway.stream(List.of(PRIMARY, BACKUP), List.of(UserMessage.from("你好")), CONTEXT,
            tokens::add, () -> completed.set(true), error::set);
        handler.get().onPartialResponse("来自备用模型");
        handler.get().onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from("来自备用模型")).build());

        assertThat(tokens).containsExactly("来自备用模型");
        assertThat(completed).isTrue();
        assertThat(error.get()).isNull();
        assertThat(usages).hasSize(2);
        assertThat(usages.get(0).modelId()).isEqualTo(1L);
        assertThat(usages.get(0).success()).isFalse();
        assertThat(usages.get(0).errorMsg()).contains("unsupported model");
        assertThat(usages.get(1).modelId()).isEqualTo(2L);
        assertThat(usages.get(1).success()).isTrue();
    }

    @Test
    @DisplayName("同步 chat 抛异常：同样进入降级并切换到备用模型")
    void fallsBackWhenSynchronousChatThrows() {
        StreamingChatModel primary = mock(StreamingChatModel.class);
        when(factory.streaming(PRIMARY)).thenReturn(primary);
        doThrow(new IllegalStateException("invalid request")).when(primary)
            .chat(any(ChatRequest.class), any(StreamingChatResponseHandler.class));
        StreamingChatModel backup = mock(StreamingChatModel.class);
        when(factory.streaming(BACKUP)).thenReturn(backup);
        AtomicReference<StreamingChatResponseHandler> handler = captureHandler(backup);
        List<String> tokens = new ArrayList<>();
        AtomicBoolean completed = new AtomicBoolean(false);
        AtomicReference<Throwable> error = new AtomicReference<>();
        AiGateway gateway = new AiGateway(factory, List.of(), List.of());

        gateway.stream(List.of(PRIMARY, BACKUP), List.of(UserMessage.from("你好")), CONTEXT,
            tokens::add, () -> completed.set(true), error::set);
        handler.get().onPartialResponse("备用");
        handler.get().onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from("备用")).build());

        assertThat(tokens).containsExactly("备用");
        assertThat(completed).isTrue();
        assertThat(error.get()).isNull();
    }

    @Test
    @DisplayName("整条链都同步失败：最终回调业务 onError 并释放守卫资源")
    void reportsLastErrorWhenAllModelsFailSynchronously() {
        when(factory.streaming(PRIMARY)).thenThrow(new RuntimeException("build failed"));
        StreamingChatModel backup = mock(StreamingChatModel.class);
        when(factory.streaming(BACKUP)).thenReturn(backup);
        doThrow(new IllegalStateException("chat failed")).when(backup)
            .chat(any(ChatRequest.class), any(StreamingChatResponseHandler.class));
        RecordingGuard guard = new RecordingGuard();
        AtomicBoolean completed = new AtomicBoolean(false);
        AtomicReference<Throwable> error = new AtomicReference<>();
        AiGateway gateway = new AiGateway(factory, List.of(), List.of(guard));

        gateway.stream(List.of(PRIMARY, BACKUP), List.of(UserMessage.from("你好")), CONTEXT,
            token -> {
            }, () -> completed.set(true), error::set);

        assertThat(completed).isFalse();
        assertThat(error.get()).hasMessageContaining("chat failed");
        assertThat(guard.results).containsExactly(false);
    }

    @Test
    @DisplayName("已输出内容后同步抛异常：不再降级，直接回调失败")
    void doesNotFallbackAfterPartialOutputThenSynchronousThrow() {
        StreamingChatModel primary = mock(StreamingChatModel.class);
        when(factory.streaming(PRIMARY)).thenReturn(primary);
        doAnswer(invocation -> {
            StreamingChatResponseHandler handler = invocation.getArgument(1);
            handler.onPartialResponse("部分内容");
            throw new IllegalStateException("mid-stream failure");
        }).when(primary).chat(any(ChatRequest.class), any(StreamingChatResponseHandler.class));
        List<String> tokens = new ArrayList<>();
        AtomicBoolean completed = new AtomicBoolean(false);
        AtomicReference<Throwable> error = new AtomicReference<>();
        AiGateway gateway = new AiGateway(factory, List.of(), List.of());

        gateway.stream(List.of(PRIMARY, BACKUP), List.of(UserMessage.from("你好")), CONTEXT,
            tokens::add, () -> completed.set(true), error::set);

        assertThat(tokens).containsExactly("部分内容");
        assertThat(completed).isFalse();
        assertThat(error.get()).hasMessageContaining("mid-stream failure");
        verify(factory, never()).streaming(BACKUP);
    }

    private static AtomicReference<StreamingChatResponseHandler> captureHandler(StreamingChatModel model) {
        AtomicReference<StreamingChatResponseHandler> reference = new AtomicReference<>();
        doAnswer(invocation -> {
            reference.set(invocation.getArgument(1));
            return null;
        }).when(model).chat(any(ChatRequest.class), any(StreamingChatResponseHandler.class));
        return reference;
    }

    private static ModelConfig config(Long modelId, String modelKey) {
        return new ModelConfig(modelId, 2L, "openai", "https://api.example.com/v1", "sk-test",
            modelKey, null, null, Duration.ofSeconds(30), false);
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
