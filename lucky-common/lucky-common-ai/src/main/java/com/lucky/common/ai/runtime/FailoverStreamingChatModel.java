package com.lucky.common.ai.runtime;

import com.lucky.common.ai.exception.AiCallRejectedException;
import com.lucky.common.ai.exception.AiException;
import com.lucky.common.ai.model.ModelConfig;
import dev.langchain4j.model.ModelProvider;
import dev.langchain4j.model.chat.Capability;
import dev.langchain4j.model.chat.ChatRequestOptions;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.listener.ChatModelListener;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.CompleteToolCall;
import dev.langchain4j.model.chat.response.PartialResponse;
import dev.langchain4j.model.chat.response.PartialResponseContext;
import dev.langchain4j.model.chat.response.PartialThinking;
import dev.langchain4j.model.chat.response.PartialThinkingContext;
import dev.langchain4j.model.chat.response.PartialToolCall;
import dev.langchain4j.model.chat.response.PartialToolCallContext;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 带降级链的流式模型包装
 * <p>
 * 智能体由 AiServices 驱动，每轮对话自行调用模型实例，不经过 {@link com.lucky.common.ai.gateway.AiGateway#stream}，
 * 因此需要在模型包装层补上降级能力：按降级链顺序尝试，当前模型失败且尚未输出任何内容时切换下一个模型。
 * <p>
 * 降级只在「尚未输出任何内容」时发生：已经吐过 token、思考过程或工具调用后再切换模型会造成输出错乱，
 * 此时直接把异常交给调用方。
 * <p>
 * 调用前校验（配额等）抛出的 {@link AiCallRejectedException} 不触发降级：配额不足时换模型重试同样会被拒绝，
 * 还要求每个备用模型都重复校验一次，直接失败更快也更清晰。
 *
 * @author lucky
 */
@Slf4j
public class FailoverStreamingChatModel implements StreamingChatModel {

    private final List<ModelConfig> configs;

    private final List<StreamingChatModel> delegates;

    /**
     * @param configs   模型降级链，按优先级从高到低
     * @param delegates 与降级链一一对应的模型实例，通常为带计量与校验的 {@link MeteredStreamingChatModel}
     */
    public FailoverStreamingChatModel(List<ModelConfig> configs, List<StreamingChatModel> delegates) {
        if (configs == null || delegates == null || configs.isEmpty() || configs.size() != delegates.size()) {
            throw new IllegalArgumentException("模型降级链不能为空，且模型配置与实例数量必须一致");
        }
        this.configs = List.copyOf(configs);
        this.delegates = List.copyOf(delegates);
    }

    @Override
    public ChatRequestParameters defaultRequestParameters() {
        return delegates.get(0).defaultRequestParameters();
    }

    @Override
    public List<ChatModelListener> listeners() {
        return delegates.get(0).listeners();
    }

    @Override
    public ModelProvider provider() {
        return delegates.get(0).provider();
    }

    @Override
    public Set<Capability> supportedCapabilities() {
        return delegates.get(0).supportedCapabilities();
    }

    /**
     * 按降级链逐级尝试
     * <p>
     * 覆写三参 {@code chat}：二参入口默认会转调这里。每次都调用对应模型自身的 {@code chat}，
     * 让每个模型按自己的默认参数（模型名、温度等）合并请求，而不是沿用主模型的参数。
     */
    @Override
    public void chat(ChatRequest request, ChatRequestOptions options, StreamingChatResponseHandler handler) {
        attempt(0, request, options, handler);
    }

    @Override
    public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
        chat(request, handler);
    }

    private void attempt(int index, ChatRequest request, ChatRequestOptions options,
                         StreamingChatResponseHandler handler) {
        ChatExecution execution = ChatExecutionHolder.get();
        if (isCancelled(execution)) {
            log.info("调用已取消，不再尝试模型 index={}", index);
            handler.onError(new AiException("调用已取消"));
            return;
        }
        ModelConfig config = configs.get(index);
        StreamingChatModel delegate = delegates.get(index);
        AtomicBoolean emitted = new AtomicBoolean(false);
        // 完成 / 失败只受理一次：模型侧重复回调时不重复转发，也不会在已完成后再触发降级
        AtomicBoolean handled = new AtomicBoolean(false);
        try {
            delegate.chat(request, options, new StreamingChatResponseHandler() {

                @Override
                public void onPartialResponse(String token) {
                    if (forward(execution, emitted)) {
                        handler.onPartialResponse(token);
                    }
                }

                @Override
                public void onPartialResponse(PartialResponse partialResponse, PartialResponseContext context) {
                    if (forward(execution, emitted)) {
                        handler.onPartialResponse(partialResponse, context);
                    }
                }

                @Override
                public void onPartialThinking(PartialThinking partialThinking) {
                    if (forward(execution, emitted)) {
                        handler.onPartialThinking(partialThinking);
                    }
                }

                @Override
                public void onPartialThinking(PartialThinking partialThinking, PartialThinkingContext context) {
                    if (forward(execution, emitted)) {
                        handler.onPartialThinking(partialThinking, context);
                    }
                }

                @Override
                public void onPartialToolCall(PartialToolCall partialToolCall) {
                    if (forward(execution, emitted)) {
                        handler.onPartialToolCall(partialToolCall);
                    }
                }

                @Override
                public void onPartialToolCall(PartialToolCall partialToolCall, PartialToolCallContext context) {
                    if (forward(execution, emitted)) {
                        handler.onPartialToolCall(partialToolCall, context);
                    }
                }

                @Override
                public void onCompleteToolCall(CompleteToolCall completeToolCall) {
                    if (forward(execution, emitted)) {
                        handler.onCompleteToolCall(completeToolCall);
                    }
                }

                @Override
                public void onUnmappedRawEvent(Object event) {
                    if (isCancelled(execution)) {
                        return;
                    }
                    handler.onUnmappedRawEvent(event);
                }

                @Override
                public void onCompleteResponse(ChatResponse response) {
                    if (!handled.compareAndSet(false, true)) {
                        return;
                    }
                    if (index > 0) {
                        log.info("模型降级成功 index={} model={}", index, config.modelKey());
                    }
                    handler.onCompleteResponse(response);
                }

                @Override
                public void onError(Throwable error) {
                    if (!handled.compareAndSet(false, true)) {
                        return;
                    }
                    handleFailure(index, emitted.get(), error, request, options, handler);
                }
            });
        } catch (Exception e) {
            // 模型实现同步抛错（如参数校验失败、构建请求异常）同样进入降级判断；
            // 若该次尝试已经回调过完成或失败，则忽略这次同步异常，避免重复降级
            if (handled.compareAndSet(false, true)) {
                handleFailure(index, emitted.get(), e, request, options, handler);
            }
        }
    }

    /**
     * 是否允许把增量回调转发给业务侧并标记「已输出内容」；已取消的流不再透传任何增量
     */
    private boolean forward(ChatExecution execution, AtomicBoolean emitted) {
        if (isCancelled(execution)) {
            return false;
        }
        emitted.set(true);
        return true;
    }

    private boolean isCancelled(ChatExecution execution) {
        return execution != null && execution.isCancelled();
    }

    private void handleFailure(int index, boolean emitted, Throwable error, ChatRequest request,
                               ChatRequestOptions options, StreamingChatResponseHandler handler) {
        ModelConfig config = configs.get(index);
        if (emitted) {
            handler.onError(error);
            return;
        }
        if (error instanceof AiCallRejectedException) {
            // 配额等调用前校验失败：换模型也会被拒绝，直接失败
            handler.onError(error);
            return;
        }
        if (isCancelled(ChatExecutionHolder.get())) {
            // 已取消的请求没有必要再换个模型重试，继续尝试只会继续消耗资源
            log.info("调用已取消，停止降级 index={} model={}", index, config.modelKey());
            handler.onError(error);
            return;
        }
        if (index + 1 >= delegates.size()) {
            handler.onError(error);
            return;
        }
        log.warn("模型调用失败，尚未输出内容，尝试降级 index={} model={} next={} reason={}",
            index, config.modelKey(), configs.get(index + 1).modelKey(), error.getMessage());
        attempt(index + 1, request, options, handler);
    }

}
