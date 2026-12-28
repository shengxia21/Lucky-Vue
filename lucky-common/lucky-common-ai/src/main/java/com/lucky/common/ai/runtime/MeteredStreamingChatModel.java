package com.lucky.common.ai.runtime;

import com.lucky.common.ai.exception.AiCallRejectedException;
import com.lucky.common.ai.exception.AiException;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiCallContextHolder;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.spi.AiCallContextPropagator;
import dev.langchain4j.model.ModelProvider;
import dev.langchain4j.model.chat.Capability;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 带上下文透传与用量采集的流式模型
 * <p>
 * AiServices 由框架自行驱动模型，工具调用、RAG 检索与后续轮次都可能发生在
 * 模型回调线程上，而业务侧的 ThreadLocal 上下文（用户快照、工具事件、评测标记等）
 * 直接在回调线程读取会拿到空值。这里在发起调用时抓取上下文快照，
 * 在每个回调执行前恢复，保证工具审批、权限过滤、知识库可见范围都能拿到正确身份。
 * <p>
 * 上下文恢复通过 {@link AiCallContextPropagator} 由业务侧注入，内核不感知具体是什么上下文。
 * <p>
 * 同时把每一轮模型调用的 Token 用量交给 {@link AiGateway} 记账——
 * AiServices 链路不经过网关的 chat/stream 方法，不补这一步调用日志会整段缺失。
 * <p>
 * 记账之外还要补「调用前校验」：配额、风控都挂在 {@code AiCallGuard} 上，
 * 而守卫原本只在网关方法里执行，AiServices 自己驱动模型实例就绕过去了。
 * 因此每轮 doChat 之前都调用 {@link AiGateway#checkGuard}，超限即中止本轮。
 *
 * @author lucky
 */
@Slf4j
public class MeteredStreamingChatModel implements StreamingChatModel {

    private final StreamingChatModel delegate;

    private final ModelConfig config;

    private final AiGateway gateway;

    private final List<AiCallContextPropagator> propagators;

    public MeteredStreamingChatModel(StreamingChatModel delegate, ModelConfig config, AiGateway gateway) {
        this(delegate, config, gateway, List.of());
    }

    public MeteredStreamingChatModel(StreamingChatModel delegate, ModelConfig config, AiGateway gateway,
                                     List<AiCallContextPropagator> propagators) {
        this.delegate = delegate;
        this.config = config;
        this.gateway = gateway;
        this.propagators = propagators == null ? List.of() : List.copyOf(propagators);
    }

    /**
     * 必须委托给真实模型
     * <p>
     * {@code StreamingChatModel.chat(...)} 会用本方法的返回值与请求参数合并，
     * 再传给 {@code doChat}。若返回框架默认参数，OpenAI 模型内部强制类型转换会抛
     * {@code ClassCastException: DefaultChatRequestParameters cannot be cast to OpenAiChatRequestParameters}。
     */
    @Override
    public ChatRequestParameters defaultRequestParameters() {
        return delegate.defaultRequestParameters();
    }

    /**
     * 观测监听器同样要透传，否则模型侧配置的日志与埋点会失效
     */
    @Override
    public List<ChatModelListener> listeners() {
        return delegate.listeners();
    }

    @Override
    public ModelProvider provider() {
        return delegate.provider();
    }

    @Override
    public Set<Capability> supportedCapabilities() {
        return delegate.supportedCapabilities();
    }

    @Override
    public void doChat(ChatRequest request, StreamingChatResponseHandler handler) {
        ContextSnapshot snapshot = ContextSnapshot.capture(propagators);
        AiCallContext callContext = resolveCallContext(snapshot);
        // 执行句柄由发起方在执行线程绑定，回调线程经上下文传播器恢复；未绑定时按不可取消处理
        ChatExecution execution = ChatExecutionHolder.get();
        if (isCancelled(execution)) {
            log.info("调用已取消，跳过本轮模型请求 model={}", config.modelKey());
            handler.onError(new AiException("调用已取消"));
            return;
        }
        AiGateway.GuardLease lease;
        try {
            // 每轮模型调用前都过一遍校验：智能体的多轮工具调用会反复消耗 Token，
            // 只在会话开始时校验一次，长任务依旧能把额度跑穿
            lease = gateway.checkGuard(callContext);
        } catch (Exception e) {
            log.warn("智能体调用前校验未通过 model={} reason={}", config.modelKey(), e.getMessage());
            handler.onError(asRejected(e));
            return;
        }
        // 取消时立即释放租约：即使上游模型迟迟不回调，配额预扣也不会一直挂到过期
        if (execution != null) {
            execution.onCancel(() -> lease.finish(false));
        }
        long start = System.currentTimeMillis();
        // 兼容模型侧重复回调（先完成后失败再失败等），完成、失败与取消收尾只走一次
        AtomicBoolean handled = new AtomicBoolean(false);
        try {
            delegate.doChat(request, new StreamingChatResponseHandler() {

                @Override
                public void onPartialResponse(String token) {
                    forward(execution, () -> snapshot.run(propagators, () -> handler.onPartialResponse(token)));
                }

                @Override
                public void onPartialResponse(PartialResponse partialResponse, PartialResponseContext context) {
                    forward(execution,
                        () -> snapshot.run(propagators, () -> handler.onPartialResponse(partialResponse, context)));
                }

                @Override
                public void onPartialThinking(PartialThinking partialThinking) {
                    forward(execution, () -> snapshot.run(propagators, () -> handler.onPartialThinking(partialThinking)));
                }

                @Override
                public void onPartialThinking(PartialThinking partialThinking, PartialThinkingContext context) {
                    forward(execution,
                        () -> snapshot.run(propagators, () -> handler.onPartialThinking(partialThinking, context)));
                }

                @Override
                public void onPartialToolCall(PartialToolCall partialToolCall) {
                    forward(execution, () -> snapshot.run(propagators, () -> handler.onPartialToolCall(partialToolCall)));
                }

                @Override
                public void onPartialToolCall(PartialToolCall partialToolCall, PartialToolCallContext context) {
                    forward(execution,
                        () -> snapshot.run(propagators, () -> handler.onPartialToolCall(partialToolCall, context)));
                }

                @Override
                public void onCompleteToolCall(CompleteToolCall completeToolCall) {
                    forward(execution, () -> snapshot.run(propagators, () -> handler.onCompleteToolCall(completeToolCall)));
                }

                @Override
                public void onUnmappedRawEvent(Object event) {
                    forward(execution, () -> snapshot.run(propagators, () -> handler.onUnmappedRawEvent(event)));
                }

                @Override
                public void onCompleteResponse(ChatResponse response) {
                    if (!handled.compareAndSet(false, true)) {
                        return;
                    }
                    if (isCancelled(execution)) {
                        finishCancelled(callContext, start, lease, snapshot, handler);
                        return;
                    }
                    record(callContext, response, start, true, null);
                    lease.finish(true);
                    snapshot.run(propagators, () -> handler.onCompleteResponse(response));
                }

                @Override
                public void onError(Throwable error) {
                    if (!handled.compareAndSet(false, true)) {
                        return;
                    }
                    if (isCancelled(execution)) {
                        finishCancelled(callContext, start, lease, snapshot, handler);
                        return;
                    }
                    record(callContext, null, start, false, error.getMessage());
                    lease.finish(false);
                    snapshot.run(propagators, () -> handler.onError(error));
                }
            });
        } catch (RuntimeException e) {
            // 模型同步抛错时同样释放守卫资源（如配额预扣）
            lease.finish(false);
            throw e;
        }
    }

    /**
     * 把守卫抛出的异常统一包装成调用前校验拒绝异常，供降级链准确识别
     */
    private AiCallRejectedException asRejected(Exception error) {
        if (error instanceof AiCallRejectedException rejected) {
            return rejected;
        }
        String message = error.getMessage() == null ? "调用前校验未通过" : error.getMessage();
        return new AiCallRejectedException(message, error);
    }

    /**
     * 取消后收尾：记一次失败用量、释放租约，并通知下游「调用已取消」结束 TokenStream
     */
    private void finishCancelled(AiCallContext callContext, long start, AiGateway.GuardLease lease,
                                 ContextSnapshot snapshot, StreamingChatResponseHandler handler) {
        record(callContext, null, start, false, "调用已取消");
        lease.finish(false);
        AiException cancelled = new AiException("调用已取消");
        snapshot.run(propagators, () -> handler.onError(cancelled));
    }

    /**
     * 回调转发前检查取消标志：已取消的流不再向业务侧推送任何内容
     */
    private void forward(ChatExecution execution, Runnable action) {
        if (isCancelled(execution)) {
            return;
        }
        action.run();
    }

    private boolean isCancelled(ChatExecution execution) {
        return execution != null && execution.isCancelled();
    }

    /**
     * 记录单轮模型调用，失败只记日志，不影响对话
     */
    private void record(AiCallContext callContext, ChatResponse response, long start,
                        boolean success, String errorMsg) {
        try {
            gateway.record(config, callContext,
                response == null ? null : response.tokenUsage(), start, success, errorMsg);
        } catch (Exception e) {
            log.debug("智能体调用计量失败 model={} reason={}", config.modelKey(), e.getMessage());
        }
    }

    /**
     * 解析本轮的调用上下文
     * <p>
     * 正常情况下由业务侧在当前线程绑定。未绑定时补一份默认上下文，而不是留空——
     * 留空会让校验与记账一起被跳过，退化成「看不见的漏口」。
     * 补出来的上下文没有既有 traceId，只能按轮次各生成一个。
     */
    private AiCallContext resolveCallContext(ContextSnapshot snapshot) {
        if (snapshot.callContext() != null) {
            return snapshot.callContext();
        }
        return AiCallContext.of(UUID.randomUUID().toString(), AiCallContext.DEFAULT_SCENE);
    }

    /**
     * 上下文快照
     *
     * @param callContext 模型调用上下文
     * @param states      各传播器抓取到的业务上下文
     */
    private record ContextSnapshot(AiCallContext callContext, List<Object> states) {

        static ContextSnapshot capture(List<AiCallContextPropagator> propagators) {
            List<Object> states = new ArrayList<>(propagators.size());
            for (AiCallContextPropagator propagator : propagators) {
                states.add(propagator.capture());
            }
            return new ContextSnapshot(AiCallContextHolder.get(), states);
        }

        /**
         * 在恢复上下文的条件下执行回调，执行完还原，避免污染线程池中的其他任务
         */
        void run(List<AiCallContextPropagator> propagators, Runnable action) {
            AiCallContext previousCall = AiCallContextHolder.get();
            if (callContext == null) {
                AiCallContextHolder.clear();
            } else {
                AiCallContextHolder.set(callContext);
            }

            List<Object> previousStates = new ArrayList<>(propagators.size());
            for (int i = 0; i < propagators.size(); i++) {
                AiCallContextPropagator propagator = propagators.get(i);
                previousStates.add(propagator.capture());
                propagator.apply(states.get(i));
            }
            try {
                action.run();
            } finally {
                if (previousCall == null) {
                    AiCallContextHolder.clear();
                } else {
                    AiCallContextHolder.set(previousCall);
                }
                for (int i = 0; i < propagators.size(); i++) {
                    AiCallContextPropagator propagator = propagators.get(i);
                    Object previous = previousStates.get(i);
                    if (previous == null) {
                        propagator.clear();
                    } else {
                        propagator.apply(previous);
                    }
                }
            }
        }

    }

}
