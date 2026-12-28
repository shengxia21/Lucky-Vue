package com.lucky.common.ai.runtime;

import com.lucky.common.ai.exception.AiCallRejectedException;
import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiCallContextHolder;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.spi.AiCallGuard;
import com.lucky.common.core.exception.ServiceException;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 智能体链路的调用前校验
 * <p>
 * AiServices 由框架自行驱动模型实例，不经过网关的 chat/stream，
 * 因此配额校验必须由这个包装层在每轮调用前补上，否则智能体场景完全不受配额约束。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class MeteredStreamingChatModelTest {

    private static final ModelConfig CONFIG = new ModelConfig(
        1L, 2L, "openai", "https://api.example.com/v1", "sk-test", "gpt-4o-mini",
        null, null, Duration.ofSeconds(30), false);

    @Mock
    private ChatModelFactory factory;

    @AfterEach
    void clearContext() {
        AiCallContextHolder.clear();
        ChatExecutionHolder.clear();
    }

    @Test
    @DisplayName("配额校验不通过时不发起模型调用，异常交由 onError 上抛")
    void stopsBeforeDelegateWhenGuardRejects() {
        AiCallRejectedException denied = new AiCallRejectedException("Token 配额已用完（用户 / 主体 9）");
        StreamingChatModel delegate = mock(StreamingChatModel.class);
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        AiCallContextHolder.set(AiCallContext.of("trace-1", "chat", 9L, 3L));

        MeteredStreamingChatModel model = new MeteredStreamingChatModel(delegate, CONFIG, gatewayOf(context -> {
            throw denied;
        }));
        model.doChat(request(), handler);

        verify(delegate, never()).doChat(any(), any());
        ArgumentCaptor<Throwable> captor = ArgumentCaptor.forClass(Throwable.class);
        verify(handler).onError(captor.capture());
        assertThat(captor.getValue()).isSameAs(denied);
    }

    @Test
    @DisplayName("未绑定调用上下文时用默认上下文补齐，校验不会因上下文缺失被跳过")
    void fallsBackToDefaultContextWhenCallContextMissing() {
        StreamingChatModel delegate = mock(StreamingChatModel.class);
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        AtomicReference<AiCallContext> seen = new AtomicReference<>();

        MeteredStreamingChatModel model = new MeteredStreamingChatModel(delegate, CONFIG, gatewayOf(seen::set));
        model.doChat(request(), handler);

        assertThat(seen.get()).isNotNull();
        assertThat(seen.get().scene()).isEqualTo(AiCallContext.DEFAULT_SCENE);
        assertThat(seen.get().traceId()).isNotBlank();
        verify(delegate).doChat(any(), any());
    }

    @Test
    @DisplayName("守卫抛出其他异常：统一包装为校验拒绝异常，降级链可识别")
    void wrapsUnknownGuardExceptionAsRejection() {
        StreamingChatModel delegate = mock(StreamingChatModel.class);
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        MeteredStreamingChatModel model = new MeteredStreamingChatModel(delegate, CONFIG, gatewayOf(context -> {
            throw new IllegalStateException("风控组件异常");
        }));

        model.doChat(request(), handler);

        ArgumentCaptor<Throwable> captor = ArgumentCaptor.forClass(Throwable.class);
        verify(handler).onError(captor.capture());
        assertThat(captor.getValue()).isInstanceOf(AiCallRejectedException.class)
            .hasMessageContaining("风控组件异常")
            .hasCauseInstanceOf(IllegalStateException.class);
        verify(delegate, never()).doChat(any(), any());
    }

    @Test
    @DisplayName("每轮调用成功：守卫收尾收到成功回执")
    void finishesGuardLeaseWithSuccessOnComplete() {
        StreamingChatModel delegate = mock(StreamingChatModel.class);
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        AtomicReference<StreamingChatResponseHandler> delegateHandler = new AtomicReference<>();
        doAnswer(invocation -> {
            delegateHandler.set(invocation.getArgument(1));
            return null;
        }).when(delegate).doChat(any(ChatRequest.class), any(StreamingChatResponseHandler.class));
        RecordingGuard guard = new RecordingGuard();
        MeteredStreamingChatModel model = new MeteredStreamingChatModel(delegate, CONFIG, gatewayOf(guard));

        model.doChat(request(), handler);
        delegateHandler.get().onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from("ok")).build());

        assertThat(guard.results).containsExactly(true);
        verify(handler).onCompleteResponse(any());
    }

    @Test
    @DisplayName("每轮调用失败：守卫收尾收到失败回执，释放配额预扣")
    void finishesGuardLeaseWithFailureOnError() {
        StreamingChatModel delegate = mock(StreamingChatModel.class);
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        AtomicReference<StreamingChatResponseHandler> delegateHandler = new AtomicReference<>();
        doAnswer(invocation -> {
            delegateHandler.set(invocation.getArgument(1));
            return null;
        }).when(delegate).doChat(any(ChatRequest.class), any(StreamingChatResponseHandler.class));
        RecordingGuard guard = new RecordingGuard();
        MeteredStreamingChatModel model = new MeteredStreamingChatModel(delegate, CONFIG, gatewayOf(guard));

        model.doChat(request(), handler);
        delegateHandler.get().onError(new RuntimeException("model down"));

        assertThat(guard.results).containsExactly(false);
        verify(handler).onError(any());
    }

    @Test
    @DisplayName("模型重复回调：只计量与收尾一次，完成后的错误被忽略")
    void ignoresDuplicateCallbacks() {
        StreamingChatModel delegate = mock(StreamingChatModel.class);
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        AtomicReference<StreamingChatResponseHandler> delegateHandler = new AtomicReference<>();
        doAnswer(invocation -> {
            delegateHandler.set(invocation.getArgument(1));
            return null;
        }).when(delegate).doChat(any(ChatRequest.class), any(StreamingChatResponseHandler.class));
        RecordingGuard guard = new RecordingGuard();
        MeteredStreamingChatModel model = new MeteredStreamingChatModel(delegate, CONFIG, gatewayOf(guard));

        model.doChat(request(), handler);
        delegateHandler.get().onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from("ok")).build());
        delegateHandler.get().onError(new RuntimeException("late error"));

        assertThat(guard.results).containsExactly(true);
        verify(handler).onCompleteResponse(any());
        verify(handler, never()).onError(any());
    }

    @Test
    @DisplayName("调用已取消：不发起本轮模型请求，校验与租约都不再触发")
    void skipsDelegateWhenCancelledBeforeRound() {
        StreamingChatModel delegate = mock(StreamingChatModel.class);
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        RecordingGuard guard = new RecordingGuard();
        ChatExecution execution = new ChatExecution();
        execution.cancel();
        ChatExecutionHolder.set(execution);
        MeteredStreamingChatModel model = new MeteredStreamingChatModel(delegate, CONFIG, gatewayOf(guard));

        model.doChat(request(), handler);

        verify(delegate, never()).doChat(any(), any());
        assertThat(guard.results).isEmpty();
        ArgumentCaptor<Throwable> captor = ArgumentCaptor.forClass(Throwable.class);
        verify(handler).onError(captor.capture());
        assertThat(captor.getValue()).hasMessageContaining("调用已取消");
    }

    @Test
    @DisplayName("回调期间被取消：不再转发增量，完成时按失败收尾并下发取消原因")
    void dropsCallbacksAfterCancel() {
        StreamingChatModel delegate = mock(StreamingChatModel.class);
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        AtomicReference<StreamingChatResponseHandler> delegateHandler = new AtomicReference<>();
        doAnswer(invocation -> {
            delegateHandler.set(invocation.getArgument(1));
            return null;
        }).when(delegate).doChat(any(ChatRequest.class), any(StreamingChatResponseHandler.class));
        RecordingGuard guard = new RecordingGuard();
        ChatExecution execution = new ChatExecution();
        ChatExecutionHolder.set(execution);
        MeteredStreamingChatModel model = new MeteredStreamingChatModel(delegate, CONFIG, gatewayOf(guard));

        model.doChat(request(), handler);
        execution.cancel();
        delegateHandler.get().onPartialResponse("late-token");
        delegateHandler.get().onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from("ok")).build());

        assertThat(guard.results).containsExactly(false);
        verify(handler, never()).onPartialResponse(anyString());
        verify(handler, never()).onCompleteResponse(any());
        verify(handler).onError(any());
    }

    @Test
    @DisplayName("取消时立即释放租约：上游模型迟迟不回调也不会悬挂配额预扣")
    void releasesLeaseImmediatelyOnCancel() {
        StreamingChatModel delegate = mock(StreamingChatModel.class);
        RecordingGuard guard = new RecordingGuard();
        ChatExecution execution = new ChatExecution();
        ChatExecutionHolder.set(execution);
        MeteredStreamingChatModel model = new MeteredStreamingChatModel(delegate, CONFIG, gatewayOf(guard));

        model.doChat(request(), mock(StreamingChatResponseHandler.class));
        execution.cancel();

        assertThat(guard.results).containsExactly(false);
    }

    private static ChatRequest request() {
        return ChatRequest.builder().messages(UserMessage.from("订单 A1001 到哪了")).build();
    }

    private AiGateway gatewayOf(AiCallGuard guard) {
        return new AiGateway(factory, List.of(), List.of(guard));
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
