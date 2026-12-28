package com.lucky.common.ai.runtime;

import com.lucky.common.ai.exception.AiCallRejectedException;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.core.exception.ServiceException;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatRequestOptions;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 智能体模型降级链
 * <p>
 * 主模型在输出任何内容前失败时切换到备用模型；已经输出内容、配额校验拒绝、
 * 最后一个模型也失败时直接上抛错误，不再切换。
 *
 * @author lucky
 */
class FailoverStreamingChatModelTest {

    private static final ModelConfig PRIMARY = config(1L, "primary-model");
    private static final ModelConfig BACKUP = config(2L, "backup-model");

    @AfterEach
    void clearExecution() {
        ChatExecutionHolder.clear();
    }

    @Test
    @DisplayName("主模型未输出内容即失败：自动切换备用模型并完成输出")
    void fallsBackToBackupWhenPrimaryFailsBeforeOutput() {
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        FailoverStreamingChatModel model = new FailoverStreamingChatModel(List.of(PRIMARY, BACKUP),
            List.of(failing(new RuntimeException("primary down")), emitting("from-backup")));

        model.chat(request(), handler);

        verify(handler).onPartialResponse("from-backup");
        verify(handler).onCompleteResponse(any(ChatResponse.class));
        verify(handler, never()).onError(any());
    }

    @Test
    @DisplayName("主模型同步抛异常：同样进入降级并切换备用模型")
    void fallsBackWhenPrimaryThrowsSynchronously() {
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        StreamingChatModel primary = new StreamingChatModel() {
            @Override
            public void chat(ChatRequest request, ChatRequestOptions options, StreamingChatResponseHandler h) {
                throw new IllegalStateException("invalid request");
            }
        };
        FailoverStreamingChatModel model = new FailoverStreamingChatModel(List.of(PRIMARY, BACKUP),
            List.of(primary, emitting("from-backup")));

        model.chat(request(), handler);

        verify(handler).onPartialResponse("from-backup");
        verify(handler).onCompleteResponse(any(ChatResponse.class));
        verify(handler, never()).onError(any());
    }

    @Test
    @DisplayName("主模型已输出内容后失败：不切换备用模型，直接上抛错误")
    void doesNotFallbackAfterContentEmitted() {
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        AtomicBoolean backupCalled = new AtomicBoolean(false);
        StreamingChatModel primary = new StreamingChatModel() {
            @Override
            public void chat(ChatRequest request, ChatRequestOptions options, StreamingChatResponseHandler h) {
                h.onPartialResponse("partial");
                h.onError(new RuntimeException("connection reset"));
            }
        };
        StreamingChatModel backup = new StreamingChatModel() {
            @Override
            public void chat(ChatRequest request, ChatRequestOptions options, StreamingChatResponseHandler h) {
                backupCalled.set(true);
            }
        };
        FailoverStreamingChatModel model = new FailoverStreamingChatModel(List.of(PRIMARY, BACKUP),
            List.of(primary, backup));

        model.chat(request(), handler);

        assertThat(backupCalled).isFalse();
        verify(handler).onPartialResponse("partial");
        verify(handler).onError(any(RuntimeException.class));
        verify(handler, never()).onCompleteResponse(any());
    }

    @Test
    @DisplayName("调用前校验拒绝（配额等）：不触发降级，直接返回业务异常")
    void doesNotFallbackOnGuardRejection() {
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        AiCallRejectedException denied = new AiCallRejectedException("Token 配额已用完");
        AtomicBoolean backupCalled = new AtomicBoolean(false);
        StreamingChatModel backup = new StreamingChatModel() {
            @Override
            public void chat(ChatRequest request, ChatRequestOptions options, StreamingChatResponseHandler h) {
                backupCalled.set(true);
            }
        };
        FailoverStreamingChatModel model = new FailoverStreamingChatModel(List.of(PRIMARY, BACKUP),
            List.of(failing(denied), backup));

        model.chat(request(), handler);

        assertThat(backupCalled).isFalse();
        verify(handler).onError(denied);
        verify(handler, never()).onCompleteResponse(any());
    }

    @Test
    @DisplayName("普通业务异常不属于校验拒绝：未输出内容时仍尝试降级")
    void stillFallsBackOnOrdinaryBusinessException() {
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        FailoverStreamingChatModel model = new FailoverStreamingChatModel(List.of(PRIMARY, BACKUP),
            List.of(failing(new ServiceException("上游临时异常")), emitting("from-backup")));

        model.chat(request(), handler);

        verify(handler).onCompleteResponse(any(ChatResponse.class));
        verify(handler, never()).onError(any());
    }

    @Test
    @DisplayName("整条链都失败：返回最后一个模型的错误")
    void reportsLastErrorWhenAllModelsFail() {
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        RuntimeException backupError = new RuntimeException("backup down");
        FailoverStreamingChatModel model = new FailoverStreamingChatModel(List.of(PRIMARY, BACKUP),
            List.of(failing(new RuntimeException("primary down")), failing(backupError)));

        model.chat(request(), handler);

        verify(handler).onError(backupError);
        verify(handler, never()).onCompleteResponse(any());
    }

    @Test
    @DisplayName("降级链为空或配置与实例数量不一致时拒绝装配")
    void rejectsInvalidChain() {
        assertThatThrownBy(() -> new FailoverStreamingChatModel(List.of(), List.of()))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FailoverStreamingChatModel(List.of(PRIMARY, BACKUP), List.of(emitting("x"))))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FailoverStreamingChatModel(null, List.of(emitting("x"))))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("已取消：不尝试任何模型，直接回调取消原因")
    void skipsAllModelsWhenCancelled() {
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        AtomicBoolean primaryCalled = new AtomicBoolean(false);
        ChatExecution execution = new ChatExecution();
        execution.cancel();
        ChatExecutionHolder.set(execution);
        StreamingChatModel primary = new StreamingChatModel() {
            @Override
            public void chat(ChatRequest request, ChatRequestOptions options, StreamingChatResponseHandler h) {
                primaryCalled.set(true);
            }
        };

        FailoverStreamingChatModel model = new FailoverStreamingChatModel(List.of(PRIMARY, BACKUP),
            List.of(primary, emitting("from-backup")));
        model.chat(request(), handler);

        assertThat(primaryCalled).isFalse();
        verify(handler).onError(any());
        verify(handler, never()).onCompleteResponse(any());
    }

    @Test
    @DisplayName("输出期间被取消：不再转发增量，也不切换备用模型")
    void stopsFallbackWhenCancelledMidStream() {
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        AtomicBoolean backupCalled = new AtomicBoolean(false);
        ChatExecution execution = new ChatExecution();
        ChatExecutionHolder.set(execution);
        StreamingChatModel primary = new StreamingChatModel() {
            @Override
            public void chat(ChatRequest request, ChatRequestOptions options, StreamingChatResponseHandler h) {
                h.onPartialResponse("partial");
                execution.cancel();
                h.onPartialResponse("late");
                h.onError(new RuntimeException("connection reset"));
            }
        };
        StreamingChatModel backup = new StreamingChatModel() {
            @Override
            public void chat(ChatRequest request, ChatRequestOptions options, StreamingChatResponseHandler h) {
                backupCalled.set(true);
            }
        };

        FailoverStreamingChatModel model = new FailoverStreamingChatModel(List.of(PRIMARY, BACKUP),
            List.of(primary, backup));
        model.chat(request(), handler);

        assertThat(backupCalled).isFalse();
        verify(handler).onPartialResponse("partial");
        verify(handler, never()).onPartialResponse("late");
        verify(handler).onError(any(RuntimeException.class));
    }

    @Test
    @DisplayName("模型先完成再回调错误：不重复回调，也不触发降级")
    void ignoresErrorAfterCompletion() {
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        AtomicBoolean backupCalled = new AtomicBoolean(false);
        StreamingChatModel primary = new StreamingChatModel() {
            @Override
            public void chat(ChatRequest request, ChatRequestOptions options, StreamingChatResponseHandler h) {
                h.onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from("ok")).build());
                h.onError(new RuntimeException("late error"));
            }
        };
        StreamingChatModel backup = new StreamingChatModel() {
            @Override
            public void chat(ChatRequest request, ChatRequestOptions options, StreamingChatResponseHandler h) {
                backupCalled.set(true);
            }
        };

        FailoverStreamingChatModel model = new FailoverStreamingChatModel(List.of(PRIMARY, BACKUP),
            List.of(primary, backup));
        model.chat(request(), handler);

        assertThat(backupCalled).isFalse();
        verify(handler).onCompleteResponse(any());
        verify(handler, never()).onError(any());
    }

    private static ChatRequest request() {
        return ChatRequest.builder().messages(UserMessage.from("你好")).build();
    }

    private static StreamingChatModel failing(Throwable error) {
        return new StreamingChatModel() {
            @Override
            public void chat(ChatRequest request, ChatRequestOptions options, StreamingChatResponseHandler handler) {
                handler.onError(error);
            }
        };
    }

    private static StreamingChatModel emitting(String token) {
        return new StreamingChatModel() {
            @Override
            public void chat(ChatRequest request, ChatRequestOptions options, StreamingChatResponseHandler handler) {
                handler.onPartialResponse(token);
                handler.onCompleteResponse(ChatResponse.builder().aiMessage(AiMessage.from(token)).build());
            }
        };
    }

    private static ModelConfig config(Long modelId, String modelKey) {
        return new ModelConfig(modelId, 2L, "openai", "https://api.example.com/v1", "sk-test",
            modelKey, null, null, Duration.ofSeconds(30), false);
    }

}
