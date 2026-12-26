package com.lucky.common.ai.gateway;

import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.runtime.ChatExecution;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 流式降级的取消链路
 * <p>
 * 客户端断开或超时后，取消句柄必须同时止住两件事：不再向业务层回调增量与结束事件，
 * 以及不再进入下一轮模型降级。否则用户已经关掉页面，服务端还在继续消耗 Token。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiGatewayStreamCancelTest {

    private static final AiCallContext CONTEXT = AiCallContext.of("trace-1", "chat", 9L, 3L);

    @Mock
    private ChatModelFactory factory;

    @Test
    @DisplayName("调用前已取消：不发起任何模型请求，也不回调错误")
    void cancelledBeforeStartSkipsModelCall() {
        AiGateway gateway = new AiGateway(factory, List.of(), List.of());
        ChatExecution execution = new ChatExecution();
        execution.cancel();
        AtomicBoolean errored = new AtomicBoolean(false);

        gateway.stream(List.of(config(1L), config(2L)), List.of(UserMessage.from("你好")), CONTEXT,
            token -> {
            }, () -> {
            }, error -> errored.set(true), execution);

        assertThat(errored).isFalse();
        verify(factory, never()).streaming(any());
    }

    @Test
    @DisplayName("降级前已取消：模型报错后不再尝试备用模型，也不回调业务失败")
    void cancelBeforeFallbackStopsNextModel() {
        ModelConfig primary = config(1L);
        ModelConfig backup = config(2L);
        StreamingChatModel primaryModel = mock(StreamingChatModel.class);
        when(factory.streaming(primary)).thenReturn(primaryModel);
        AtomicReference<StreamingChatResponseHandler> handler = captureHandler(primaryModel);
        AtomicReference<Throwable> error = new AtomicReference<>();
        ChatExecution execution = new ChatExecution();
        AiGateway gateway = new AiGateway(factory, List.of(), List.of());

        gateway.stream(List.of(primary, backup), List.of(UserMessage.from("你好")), CONTEXT,
            token -> {
            }, () -> {
            }, error::set, execution);
        execution.cancel();
        handler.get().onError(new RuntimeException("connection reset"));

        verify(factory, never()).streaming(backup);
        assertThat(error.get()).isNull();
    }

    @Test
    @DisplayName("推流过程中取消：后续 token、完成回调都不再触发")
    void cancelDuringStreamingSuppressesFurtherCallbacks() {
        ModelConfig primary = config(1L);
        StreamingChatModel model = mock(StreamingChatModel.class);
        when(factory.streaming(primary)).thenReturn(model);
        AtomicReference<StreamingChatResponseHandler> handler = captureHandler(model);
        List<String> tokens = new ArrayList<>();
        AtomicBoolean completed = new AtomicBoolean(false);
        ChatExecution execution = new ChatExecution();
        AiGateway gateway = new AiGateway(factory, List.of(), List.of());

        gateway.stream(List.of(primary), List.of(UserMessage.from("你好")), CONTEXT,
            token -> {
                tokens.add(token);
                // 模拟推送失败（客户端已断开）后请求取消
                execution.cancel();
            },
            () -> completed.set(true), error -> {
            }, execution);
        handler.get().onPartialResponse("第一段");
        handler.get().onPartialResponse("第二段");
        handler.get().onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from("第一段第二段")).build());

        assertThat(tokens).containsExactly("第一段");
        assertThat(completed).isFalse();
        assertThat(execution.isCancelled()).isTrue();
    }

    @Test
    @DisplayName("未取消时模型报错仍按原逻辑降级到备用模型")
    void errorFallsBackWhenNotCancelled() {
        ModelConfig primary = config(1L);
        ModelConfig backup = config(2L);
        StreamingChatModel primaryModel = mock(StreamingChatModel.class);
        StreamingChatModel backupModel = mock(StreamingChatModel.class);
        when(factory.streaming(primary)).thenReturn(primaryModel);
        when(factory.streaming(backup)).thenReturn(backupModel);
        AtomicReference<StreamingChatResponseHandler> primaryHandler = captureHandler(primaryModel);
        AtomicReference<StreamingChatResponseHandler> backupHandler = captureHandler(backupModel);
        List<String> tokens = new ArrayList<>();
        AtomicBoolean completed = new AtomicBoolean(false);
        ChatExecution execution = new ChatExecution();
        AiGateway gateway = new AiGateway(factory, List.of(), List.of());

        gateway.stream(List.of(primary, backup), List.of(UserMessage.from("你好")), CONTEXT,
            tokens::add, () -> completed.set(true), error -> {
            }, execution);
        primaryHandler.get().onError(new RuntimeException("primary down"));
        backupHandler.get().onPartialResponse("备用模型");
        backupHandler.get().onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from("备用模型")).build());

        assertThat(tokens).containsExactly("备用模型");
        assertThat(completed).isTrue();
    }

    @Test
    @DisplayName("断开后取消：中断阻塞中的执行线程，且不再进入下一轮降级")
    void cancelInterruptsBlockedWorkerAndStopsFallback() throws Exception {
        ModelConfig primary = config(1L);
        ModelConfig backup = config(2L);
        StreamingChatModel primaryModel = mock(StreamingChatModel.class);
        when(factory.streaming(primary)).thenReturn(primaryModel);
        AtomicBoolean entered = new AtomicBoolean(false);
        AtomicBoolean interrupted = new AtomicBoolean(false);
        AtomicBoolean errored = new AtomicBoolean(false);
        doAnswer(invocation -> {
            StreamingChatResponseHandler handler = invocation.getArgument(1);
            entered.set(true);
            try {
                Thread.sleep(TimeUnit.SECONDS.toMillis(5));
            } catch (InterruptedException e) {
                interrupted.set(true);
                handler.onError(e);
            }
            return null;
        }).when(primaryModel).chat(any(ChatRequest.class), any(StreamingChatResponseHandler.class));

        ChatExecution execution = new ChatExecution();
        AiGateway gateway = new AiGateway(factory, List.of(), List.of());
        Thread worker = new Thread(() -> {
            execution.bind(Thread.currentThread());
            try {
                gateway.stream(List.of(primary, backup), List.of(UserMessage.from("你好")), CONTEXT,
                    token -> {
                    }, () -> {
                    }, error -> errored.set(true), execution);
            } finally {
                execution.finish();
            }
        }, "stream-worker");
        worker.start();
        long deadline = System.currentTimeMillis() + 2000;
        while (!entered.get() && System.currentTimeMillis() < deadline) {
            Thread.sleep(5);
        }
        assertThat(entered).isTrue();

        // 模拟 SSE 超时：容器线程触发取消
        execution.cancel();
        worker.join(TimeUnit.SECONDS.toMillis(2));

        assertThat(worker.isAlive()).isFalse();
        assertThat(interrupted).isTrue();
        assertThat(errored).isFalse();
        verify(factory, never()).streaming(backup);
    }

    private static AtomicReference<StreamingChatResponseHandler> captureHandler(StreamingChatModel model) {
        AtomicReference<StreamingChatResponseHandler> reference = new AtomicReference<>();
        doAnswer(invocation -> {
            reference.set(invocation.getArgument(1));
            return null;
        }).when(model).chat(any(ChatRequest.class), any(StreamingChatResponseHandler.class));
        return reference;
    }

    private static ModelConfig config(Long modelId) {
        return new ModelConfig(modelId, 2L, "openai", "https://api.example.com/v1", "sk-test",
            "gpt-4o-mini", null, null, Duration.ofSeconds(30), false);
    }

}
