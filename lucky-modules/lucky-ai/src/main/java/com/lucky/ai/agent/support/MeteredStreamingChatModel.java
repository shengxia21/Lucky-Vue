package com.lucky.ai.agent.support;

import com.lucky.ai.support.AiUserContext;
import com.lucky.ai.support.EvalExecutionMarker;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiCallContextHolder;
import com.lucky.common.ai.model.ModelConfig;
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

import java.util.List;
import java.util.Set;

/**
 * 带上下文透传与用量采集的流式模型
 * <p>
 * AiServices 由框架自行驱动模型，工具调用、RAG 检索与后续轮次都可能发生在
 * 模型回调线程上，而 {@code ToolExecutionContext}、{@code AiUserContext} 都是 ThreadLocal，
 * 直接在回调线程读取会拿到空值。这里在发起调用时抓取上下文快照，
 * 在每个回调执行前恢复，保证工具审批、权限过滤、知识库可见范围都能拿到正确身份。
 * <p>
 * 同时把每一轮模型调用的 Token 用量交给 {@link AiGateway} 记账——
 * AiServices 链路不经过网关的 chat/stream 方法，不补这一步调用日志会整段缺失。
 *
 * @author lucky
 */
@Slf4j
public class MeteredStreamingChatModel implements StreamingChatModel {

    private final StreamingChatModel delegate;

    private final ModelConfig config;

    private final AiGateway gateway;

    public MeteredStreamingChatModel(StreamingChatModel delegate, ModelConfig config, AiGateway gateway) {
        this.delegate = delegate;
        this.config = config;
        this.gateway = gateway;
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
        ContextSnapshot snapshot = ContextSnapshot.capture();
        long start = System.currentTimeMillis();
        delegate.doChat(request, new StreamingChatResponseHandler() {

            @Override
            public void onPartialResponse(String token) {
                snapshot.run(() -> handler.onPartialResponse(token));
            }

            @Override
            public void onPartialResponse(PartialResponse partialResponse, PartialResponseContext context) {
                snapshot.run(() -> handler.onPartialResponse(partialResponse, context));
            }

            @Override
            public void onPartialThinking(PartialThinking partialThinking) {
                snapshot.run(() -> handler.onPartialThinking(partialThinking));
            }

            @Override
            public void onPartialThinking(PartialThinking partialThinking, PartialThinkingContext context) {
                snapshot.run(() -> handler.onPartialThinking(partialThinking, context));
            }

            @Override
            public void onPartialToolCall(PartialToolCall partialToolCall) {
                snapshot.run(() -> handler.onPartialToolCall(partialToolCall));
            }

            @Override
            public void onPartialToolCall(PartialToolCall partialToolCall, PartialToolCallContext context) {
                snapshot.run(() -> handler.onPartialToolCall(partialToolCall, context));
            }

            @Override
            public void onCompleteToolCall(CompleteToolCall completeToolCall) {
                snapshot.run(() -> handler.onCompleteToolCall(completeToolCall));
            }

            @Override
            public void onUnmappedRawEvent(Object event) {
                snapshot.run(() -> handler.onUnmappedRawEvent(event));
            }

            @Override
            public void onCompleteResponse(ChatResponse response) {
                record(snapshot, response, start, true, null);
                snapshot.run(() -> handler.onCompleteResponse(response));
            }

            @Override
            public void onError(Throwable error) {
                record(snapshot, null, start, false, error.getMessage());
                snapshot.run(() -> handler.onError(error));
            }
        });
    }

    /**
     * 记录单轮模型调用，失败只记日志，不影响对话
     */
    private void record(ContextSnapshot snapshot, ChatResponse response, long start,
                        boolean success, String errorMsg) {
        try {
            gateway.record(config, snapshot.callContext(),
                response == null ? null : response.tokenUsage(), start, success, errorMsg);
        } catch (Exception e) {
            log.debug("智能体调用计量失败 model={} reason={}", config.modelKey(), e.getMessage());
        }
    }

    /**
     * 上下文快照
     *
     * @param toolContext 工具事件上下文
     * @param userContext 用户上下文
     * @param callContext 模型调用上下文
     */
    private record ContextSnapshot(ToolExecutionContext.Context toolContext,
                                   AiUserContext userContext,
                                   AiCallContext callContext,
                                   boolean evalActive) {

        static ContextSnapshot capture() {
            return new ContextSnapshot(
                ToolExecutionContext.get(),
                AiUserContext.get(),
                AiCallContextHolder.get(),
                EvalExecutionMarker.isActive()
            );
        }

        /**
         * 在恢复上下文的条件下执行回调，执行完还原，避免污染线程池中的其他任务
         */
        void run(Runnable action) {
            ToolExecutionContext.Context previousTool = ToolExecutionContext.get();
            AiUserContext previousUser = AiUserContext.get();
            AiCallContext previousCall = AiCallContextHolder.get();
            boolean previousEval = EvalExecutionMarker.isActive();
            ToolExecutionContext.set(toolContext);
            AiUserContext.set(userContext);
            AiCallContextHolder.set(callContext);
            // 评测标记同样要跨线程带过去，否则回调线程里的工具执行器看不到标记，仍会生成审批单
            restoreEval(evalActive);
            try {
                action.run();
            } finally {
                restoreTool(previousTool);
                restoreUser(previousUser);
                restoreCall(previousCall);
                restoreEval(previousEval);
            }
        }

        private static void restoreEval(boolean active) {
            if (active) {
                EvalExecutionMarker.mark();
            } else {
                EvalExecutionMarker.clear();
            }
        }

        private static void restoreTool(ToolExecutionContext.Context previous) {
            if (previous == null) {
                ToolExecutionContext.clear();
            } else {
                ToolExecutionContext.set(previous);
            }
        }

        private static void restoreUser(AiUserContext previous) {
            if (previous == null) {
                AiUserContext.clear();
            } else {
                AiUserContext.set(previous);
            }
        }

        private static void restoreCall(AiCallContext previous) {
            if (previous == null) {
                AiCallContextHolder.clear();
            } else {
                AiCallContextHolder.set(previous);
            }
        }

    }

}
