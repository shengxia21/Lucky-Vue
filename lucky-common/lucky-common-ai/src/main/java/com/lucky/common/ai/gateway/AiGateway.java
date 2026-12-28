package com.lucky.common.ai.gateway;

import com.lucky.common.ai.exception.AiException;
import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiUsage;
import com.lucky.common.ai.model.ChatResult;
import com.lucky.common.ai.model.EmbeddingResult;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.runtime.ChatExecution;
import com.lucky.common.ai.spi.AiCallGuard;
import com.lucky.common.ai.spi.AiUsageSink;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.chat.response.ChatResponseMetadata;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.FinishReason;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.model.output.TokenUsage;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * AI 调用网关
 * <p>
 * 所有模型调用的唯一入口，统一承担三件事：按优先级降级、用量计量、异常收敛。
 * 业务层不应直接使用 {@link ChatModel}，否则计量会漏。
 * <p>
 * 调用前校验（{@link AiCallGuard}）覆盖三条链路：{@link #chat}、{@link #stream}、
 * {@link #embedding}。此外 AiServices 会自行持有模型实例、不经过本类的 chat/stream，
 * 那条链路通过 {@link #checkGuard} 显式复用同一套校验，避免「只在网关里拦」的漏口。
 *
 * @author lucky
 */
@Slf4j
public class AiGateway {

    private final ChatModelFactory factory;
    private final List<AiUsageSink> sinks;
    private final List<AiCallGuard> guards;

    public AiGateway(ChatModelFactory factory, List<AiUsageSink> sinks, List<AiCallGuard> guards) {
        this.factory = factory;
        this.sinks = sinks == null ? List.of() : sinks;
        this.guards = guards == null ? List.of() : guards;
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
        GuardLease lease = checkGuard(context);
        boolean success = false;
        try {
            ChatRequest request = ChatRequest.builder().messages(messages).build();
            RuntimeException lastError = null;
            for (ModelConfig config : chain) {
                long start = System.currentTimeMillis();
                try {
                    ChatResponse response = factory.chat(config).chat(request);
                    long latencyMs = System.currentTimeMillis() - start;
                    emit(config, context, response.tokenUsage(), start, true, null);
                    success = true;
                    return toResult(response, latencyMs);
                } catch (Exception e) {
                    emit(config, context, null, start, false, e.getMessage());
                    log.warn("模型调用失败，尝试降级 model={} reason={}", config.modelKey(), e.getMessage());
                    lastError = new AiException("模型 " + config.modelKey() + " 调用失败: " + e.getMessage(), e);
                }
            }
            throw lastError != null ? lastError : new AiException("没有可用的模型配置");
        } finally {
            lease.finish(success);
        }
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
        stream(chain, messages, context, onToken, onComplete, onError, new ChatExecution());
    }

    /**
     * 流式对话，按给定顺序降级，并接入取消句柄
     * <p>
     * 句柄被取消后不再发起模型请求、不再进入下一轮降级，也不再回调增量内容、完成与失败事件。
     * 客户端断开或超时后继续换模型重试只会浪费 Token，与 SSE 断连即停止的契约对齐。
     *
     * @param chain      模型降级链
     * @param messages   消息列表
     * @param context    调用上下文
     * @param onToken    增量内容回调
     * @param onComplete 完成回调
     * @param onError    失败回调
     * @param execution  取消句柄，为空时使用独立句柄
     */
    public void stream(List<ModelConfig> chain, List<ChatMessage> messages, AiCallContext context,
                       Consumer<String> onToken, Runnable onComplete, Consumer<Throwable> onError,
                       ChatExecution execution) {
        ChatExecution handle = execution == null ? new ChatExecution() : execution;
        if (handle.isCancelled()) {
            log.info("流式调用已取消，不再发起模型请求 traceId={}", context == null ? null : context.traceId());
            return;
        }
        if (chain == null || chain.isEmpty()) {
            onError.accept(new AiException("没有可用的模型配置"));
            return;
        }
        GuardLease lease;
        try {
            lease = checkGuard(context);
        } catch (Exception e) {
            onError.accept(e);
            return;
        }
        try {
            streamAt(chain, 0, messages, context, onToken, onComplete, onError,
                new AtomicReference<>(), handle, lease);
        } catch (RuntimeException e) {
            // 同步异常也必须释放守卫资源，后续交由调用方处理
            lease.finish(false);
            throw e;
        }
    }

    /**
     * 执行调用前校验，任一不通过即抛出
     * <p>
     * 除了本类的 chat / stream / embedding，AiServices 链路也会在每轮模型调用前调用这里：
     * 那条链路由框架驱动模型实例，绕过了本类的方法，若不复用同一处校验，配额与风控
     * 在最核心的智能体场景里就是失效的。
     * <p>
     * 上下文为空时也要执行：这类调用没有用户与部门归属，但全局配额对它们依旧生效，
     * 不能因为取不到主体就整条跳过校验，否则后台任务等无身份调用会成为额度漏口。
     *
     * @param context 调用上下文，可为空
     */
    public GuardLease checkGuard(AiCallContext context) {
        if (guards.isEmpty()) {
            return new GuardLease(context, List.of());
        }
        List<AiCallGuard> acquired = new ArrayList<>(guards.size());
        try {
            for (AiCallGuard guard : guards) {
                guard.beforeCall(context);
                acquired.add(guard);
            }
        } catch (RuntimeException e) {
            // 前面的守卫已获取资源（如配额预扣），后面的守卫拒绝时要把它们回滚
            for (AiCallGuard guard : acquired) {
                safeAfterCall(guard, context, false);
            }
            throw e;
        }
        return new GuardLease(context, acquired);
    }

    private void safeAfterCall(AiCallGuard guard, AiCallContext context, boolean success) {
        try {
            guard.afterCall(context, success);
        } catch (Exception e) {
            log.error("调用守卫收尾失败，不影响主流程", e);
        }
    }

    private void streamAt(List<ModelConfig> chain, int index, List<ChatMessage> messages, AiCallContext context,
                          Consumer<String> onToken, Runnable onComplete, Consumer<Throwable> onError,
                          AtomicReference<Throwable> lastError, ChatExecution execution, GuardLease lease) {
        if (execution.isCancelled()) {
            log.info("流式调用已取消，停止尝试模型 index={}", index);
            lease.finish(false);
            return;
        }
        if (index >= chain.size()) {
            try {
                onError.accept(lastError.get() != null ? lastError.get() : new AiException("没有可用的模型配置"));
            } finally {
                lease.finish(false);
            }
            return;
        }
        ModelConfig config = chain.get(index);
        long start = System.currentTimeMillis();
        AtomicBoolean emitted = new AtomicBoolean(false);
        // 回调结束（完成/失败）与同步异常只能走一次收尾，避免重复降级或重复回调
        AtomicBoolean handled = new AtomicBoolean(false);
        StreamingChatResponseHandler handler = new StreamingChatResponseHandler() {

            @Override
            public void onPartialResponse(String token) {
                if (execution.isCancelled()) {
                    return;
                }
                emitted.set(true);
                onToken.accept(token);
            }

            @Override
            public void onCompleteResponse(ChatResponse response) {
                if (!handled.compareAndSet(false, true)) {
                    return;
                }
                if (execution.isCancelled()) {
                    lease.finish(false);
                    return;
                }
                try {
                    emit(config, context, response.tokenUsage(), start, true, null);
                    onComplete.run();
                } finally {
                    lease.finish(true);
                }
            }

            @Override
            public void onError(Throwable error) {
                if (!handled.compareAndSet(false, true)) {
                    return;
                }
                handleStreamFailure(index, config, emitted.get(), error, start, chain, messages, context,
                    onToken, onComplete, onError, lastError, execution, lease);
            }
        };
        try {
            StreamingChatModel model = factory.streaming(config);
            ChatRequest request = ChatRequest.builder().messages(messages).build();
            model.chat(request, handler);
        } catch (Exception e) {
            // 模型构建或同步调用抛出的异常与异步 onError 走同一条失败/降级路径
            if (handled.compareAndSet(false, true)) {
                handleStreamFailure(index, config, emitted.get(), e, start, chain, messages, context,
                    onToken, onComplete, onError, lastError, execution, lease);
            } else {
                log.warn("流式调用同步异常发生在回调结束之后，已忽略 model={} reason={}", config.modelKey(), e.getMessage());
            }
        }
    }

    /**
     * 统一处理流式调用失败：已输出内容直接回调失败；尚未输出则记录失败用量并尝试下一模型降级
     */
    private void handleStreamFailure(int index, ModelConfig config, boolean emitted, Throwable error, long start,
                                     List<ModelConfig> chain, List<ChatMessage> messages, AiCallContext context,
                                     Consumer<String> onToken, Runnable onComplete, Consumer<Throwable> onError,
                                     AtomicReference<Throwable> lastError, ChatExecution execution, GuardLease lease) {
        emit(config, context, null, start, false, error.getMessage());
        if (execution.isCancelled()) {
            log.info("流式调用已取消，忽略异常且不再降级 model={} reason={}", config.modelKey(), error.getMessage());
            lease.finish(false);
            return;
        }
        if (emitted) {
            try {
                onError.accept(error);
            } finally {
                lease.finish(false);
            }
            return;
        }
        log.warn("流式调用失败，尚未输出内容，尝试降级 model={} reason={}", config.modelKey(), error.getMessage());
        lastError.set(error);
        streamAt(chain, index + 1, messages, context, onToken, onComplete, onError, lastError, execution, lease);
    }

    /**
     * 向量化
     * <p>
     * 与对话不同，向量化不做跨模型降级：不同模型的向量空间不通用，
     * 降级写出的向量无法与查询向量比较，只会把错误从写入推迟到检索阶段。
     * 因此这里只接受单个模型配置，失败即抛出，由调用方决定是否阻断业务。
     * <p>
     * 厂商对单次请求的文本条数普遍有限制（常见 10 条），故按批次串行调用，
     * 用量按批累加后只落一条审计记录。
     *
     * @param config    向量模型配置
     * @param texts     待向量化文本
     * @param batchSize 单次请求的文本条数，小于等于 0 时一次请求发完
     * @param context   调用上下文
     * @return 与输入顺序一致的向量集合及用量
     */
    public EmbeddingResult embedding(ModelConfig config, List<String> texts, int batchSize, AiCallContext context) {
        if (config == null) {
            throw new AiException("没有可用的向量模型配置");
        }
        if (texts == null || texts.isEmpty()) {
            return new EmbeddingResult(List.of(), 0, 0L);
        }
        // 向量化同样消耗 Token，索引与检索前都要过校验，否则这条链路是配额的漏口
        GuardLease lease = checkGuard(context);
        boolean success = false;
        int size = batchSize > 0 ? batchSize : texts.size();
        long start = System.currentTimeMillis();
        int promptTokens = 0;
        List<float[]> vectors = new ArrayList<>(texts.size());
        try {
            // 模型实例构建失败也要走守卫收尾，放在 try 之外会漏掉 lease.finish 造成预扣泄漏
            EmbeddingModel model = factory.embedding(config);
            for (int i = 0; i < texts.size(); i += size) {
                List<TextSegment> batch = texts.subList(i, Math.min(i + size, texts.size()))
                    .stream().map(TextSegment::from).toList();
                Response<List<Embedding>> response = model.embedAll(batch);
                for (Embedding embedding : response.content()) {
                    vectors.add(embedding.vector());
                }
                TokenUsage usage = response.tokenUsage();
                promptTokens += usage == null ? 0 : intOf(usage.inputTokenCount());
            }
            long latencyMs = System.currentTimeMillis() - start;
            emit(config, context, promptTokens, 0, start, true, null);
            success = true;
            return new EmbeddingResult(vectors, promptTokens, latencyMs);
        } catch (Exception e) {
            emit(config, context, promptTokens, 0, start, false, e.getMessage());
            log.warn("向量化失败 model={} reason={}", config.modelKey(), e.getMessage());
            throw new AiException("向量模型 " + config.modelKey() + " 调用失败: " + e.getMessage(), e);
        } finally {
            lease.finish(success);
        }
    }

    /**
     * 记录一次调用的用量
     * <p>
     * 供 AiServices 这类自行持有模型实例的链路使用：它们不经过 {@link #chat} / {@link #stream}，
     * 但同样需要落审计。调用方需保证 {@code context} 与本次调用匹配。
     *
     * @param config   本次调用的模型配置
     * @param context  调用上下文
     * @param usage    Token 用量，可能为空
     * @param start    调用开始时间戳
     * @param success  是否成功
     * @param errorMsg 失败原因
     */
    public void record(ModelConfig config, AiCallContext context, TokenUsage usage, long start,
                       boolean success, String errorMsg) {
        if (config == null || context == null) {
            return;
        }
        emit(config, context, usage, start, success, errorMsg);
    }

    private void emit(ModelConfig config, AiCallContext context, TokenUsage usage, long start,
                      boolean success, String errorMsg) {
        emit(config, context,
            intOf(usage == null ? null : usage.inputTokenCount()),
            intOf(usage == null ? null : usage.outputTokenCount()),
            start, success, errorMsg);
    }

    private void emit(ModelConfig config, AiCallContext context, int promptTokens, int completionTokens,
                      long start, boolean success, String errorMsg) {
        if (sinks.isEmpty()) {
            return;
        }
        // 上下文缺失时仍要上报：没有用户与部门，用量会落到全局配额上，
        // 直接跳过会让无身份调用的消耗不计入任何额度
        AiUsage aiUsage = new AiUsage(
            context == null ? null : context.traceId(),
            context == null ? null : context.scene(),
            context == null ? null : context.userId(),
            context == null ? null : context.deptId(),
            config.providerId(),
            config.modelId(),
            config.modelKey(),
            config.providerCode(),
            promptTokens,
            completionTokens,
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

    /**
     * 调用守卫租约
     * <p>
     * {@link #checkGuard} 成功获取守卫后返回，调用结束时必须 {@link #finish(boolean)} 一次，
     * 用于通知守卫收尾（如配额预扣结算/释放）。重复调用幂等，避免异常路径重复扣减。
     */
    public static final class GuardLease {

        private final AiCallContext context;

        private final List<AiCallGuard> guards;

        private final AtomicBoolean finished = new AtomicBoolean(false);

        private GuardLease(AiCallContext context, List<AiCallGuard> guards) {
            this.context = context;
            this.guards = guards;
        }

        public void finish(boolean success) {
            if (!finished.compareAndSet(false, true)) {
                return;
            }
            for (AiCallGuard guard : guards) {
                try {
                    guard.afterCall(context, success);
                } catch (Exception e) {
                    log.error("调用守卫收尾失败，不影响主流程", e);
                }
            }
        }

    }

}
