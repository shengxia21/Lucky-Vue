package com.lucky.common.ai.gateway;

import com.lucky.common.ai.exception.AiException;
import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiUsage;
import com.lucky.common.ai.model.ChatResult;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.spi.AiUsageSink;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.ChatResponseMetadata;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.output.FinishReason;
import dev.langchain4j.model.output.TokenUsage;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * AI 调用网关
 * <p>
 * 所有模型调用的唯一入口，统一承担三件事：按优先级降级、用量计量、异常收敛。
 * 业务层不应直接使用 {@link ChatModel}，否则计量会漏。
 *
 * @author lucky
 */
@Slf4j
public class AiGateway {

    private final ChatModelFactory factory;
    private final List<AiUsageSink> sinks;

    public AiGateway(ChatModelFactory factory, List<AiUsageSink> sinks) {
        this.factory = factory;
        this.sinks = sinks == null ? List.of() : sinks;
    }

    /**
     * 同步对话，按给定顺序降级
     *
     * @param chain    模型降级链，按优先级从高到低
     * @param messages 消息列表
     * @param context  调用上下文
     * @return 包含正文、Token 用量与耗时的调用结果
     */
    public ChatResult chat(List<ModelConfig> chain, List<ChatMessage> messages, AiCallContext context) {
        if (chain == null || chain.isEmpty()) {
            throw new AiException("没有可用的模型配置");
        }
        ChatRequest request = ChatRequest.builder().messages(messages).build();
        RuntimeException lastError = null;
        for (ModelConfig config : chain) {
            long start = System.currentTimeMillis();
            try {
                ChatResponse response = factory.chat(config).chat(request);
                long latencyMs = System.currentTimeMillis() - start;
                emit(config, context, response.tokenUsage(), start, true, null);
                return toResult(response, latencyMs);
            } catch (Exception e) {
                emit(config, context, null, start, false, e.getMessage());
                log.warn("模型调用失败，尝试降级 model={} reason={}", config.modelKey(), e.getMessage());
                lastError = new AiException("模型 " + config.modelKey() + " 调用失败: " + e.getMessage(), e);
            }
        }
        throw lastError != null ? lastError : new AiException("没有可用的模型配置");
    }

    /**
     * 把内核响应转换为业务可读的结果
     * <p>
     * 部分思考型模型会把内容全部输出在推理字段里，导致正文为空，
     * 因此把 Token 用量与结束原因一并带出，交由上层解释。
     */
    private ChatResult toResult(ChatResponse response, long latencyMs) {
        AiMessage message = response.aiMessage();
        String text = message == null || message.text() == null ? "" : message.text();
        TokenUsage usage = response.tokenUsage();
        ChatResponseMetadata metadata = response.metadata();
        FinishReason finishReason = metadata == null ? null : metadata.finishReason();
        return new ChatResult(
            text,
            intOf(usage == null ? null : usage.inputTokenCount()),
            intOf(usage == null ? null : usage.outputTokenCount()),
            latencyMs,
            finishReason == null ? null : finishReason.name()
        );
    }

    /**
     * 流式对话，按给定顺序降级
     * <p>
     * 降级只在「尚未输出任何内容」时发生。已经吐出 token 后再切换模型会导致内容错乱，
     * 此时直接把异常交给调用方。
     *
     * @param chain      模型降级链
     * @param messages   消息列表
     * @param context    调用上下文
     * @param onToken    增量内容回调
     * @param onComplete 完成回调
     * @param onError    失败回调
     */
    public void stream(List<ModelConfig> chain, List<ChatMessage> messages, AiCallContext context,
                       Consumer<String> onToken, Runnable onComplete, Consumer<Throwable> onError) {
        if (chain == null || chain.isEmpty()) {
            onError.accept(new AiException("没有可用的模型配置"));
            return;
        }
        streamAt(chain, 0, messages, context, onToken, onComplete, onError, new AtomicReference<>());
    }

    private void streamAt(List<ModelConfig> chain, int index, List<ChatMessage> messages, AiCallContext context,
                          Consumer<String> onToken, Runnable onComplete, Consumer<Throwable> onError,
                          AtomicReference<Throwable> lastError) {
        if (index >= chain.size()) {
            onError.accept(lastError.get() != null ? lastError.get() : new AiException("没有可用的模型配置"));
            return;
        }
        ModelConfig config = chain.get(index);
        StreamingChatModel model = factory.streaming(config);
        ChatRequest request = ChatRequest.builder().messages(messages).build();
        AtomicBoolean emitted = new AtomicBoolean(false);
        long start = System.currentTimeMillis();

        model.chat(request, new StreamingChatResponseHandler() {

            @Override
            public void onPartialResponse(String token) {
                emitted.set(true);
                onToken.accept(token);
            }

            @Override
            public void onCompleteResponse(ChatResponse response) {
                emit(config, context, response.tokenUsage(), start, true, null);
                onComplete.run();
            }

            @Override
            public void onError(Throwable error) {
                emit(config, context, null, start, false, error.getMessage());
                if (emitted.get()) {
                    onError.accept(error);
                    return;
                }
                log.warn("流式调用失败，尚未输出内容，尝试降级 model={} reason={}", config.modelKey(), error.getMessage());
                lastError.set(error);
                streamAt(chain, index + 1, messages, context, onToken, onComplete, onError, lastError);
            }
        });
    }

    private void emit(ModelConfig config, AiCallContext context, TokenUsage usage, long start,
                      boolean success, String errorMsg) {
        if (sinks.isEmpty()) {
            return;
        }
        AiUsage aiUsage = new AiUsage(
            context.traceId(),
            context.scene(),
            context.userId(),
            context.deptId(),
            config.providerId(),
            config.modelId(),
            config.modelKey(),
            config.providerCode(),
            intOf(usage == null ? null : usage.inputTokenCount()),
            intOf(usage == null ? null : usage.outputTokenCount()),
            System.currentTimeMillis() - start,
            success,
            errorMsg
        );
        for (AiUsageSink sink : sinks) {
            try {
                sink.accept(aiUsage);
            } catch (Exception e) {
                log.error("用量采集失败，不影响主流程", e);
            }
        }
    }

    private int intOf(Integer value) {
        return value == null ? 0 : value;
    }

}
