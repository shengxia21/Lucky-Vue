package com.lucky.ai.context;

import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * 工具执行上下文
 * <p>
 * LangChain4j 的 {@code ToolExecutor} 只有 request 与 memoryId 两个入参，
 * 无法直接拿到 traceId、当前 Agent 与 SSE 通道，因此用 ThreadLocal 传递。
 * <p>
 * 同步调用链直接在当前线程读取；异步回调与工具执行由业务侧上下文传播器
 * （{@link AiThreadContextPropagator}）随模型调用快照带过线程边界，回调前恢复、结束后还原。
 *
 * @author lucky
 */
public final class ToolExecutionContext {

    private static final ThreadLocal<Context> HOLDER = new ThreadLocal<>();

    private ToolExecutionContext() {
    }

    /**
     * 执行上下文
     *
     * @param traceId   链路标识
     * @param agentId   智能体ID
     * @param agentCode 智能体编码
     * @param eventSink 事件回调，用于向 SSE 推送工具调用过程
     * @param cancelled 取消信号，对话断开后为 true；无信号源时为空
     */
    public record Context(String traceId, Long agentId, String agentCode,
                          Consumer<ToolEvent> eventSink, BooleanSupplier cancelled) {

        /**
         * 无取消信号源的构造：评测等不受用户断连影响的场景使用
         */
        public Context(String traceId, Long agentId, String agentCode, Consumer<ToolEvent> eventSink) {
            this(traceId, agentId, agentCode, eventSink, null);
        }

        /**
         * 对话是否已被取消
         * <p>
         * 用户关闭页面后不应再调用任何外部系统——尤其是写操作与高风险动作，
         * 没有人会看到结果，却可能已经产生了副作用。
         */
        public boolean isCancelled() {
            return cancelled != null && cancelled.getAsBoolean();
        }

    }

    /**
     * 工具调用事件
     *
     * @param type     事件类型，取值见 {@link com.lucky.common.ai.event.ToolEventTypes}
     * @param toolCode 工具编码
     * @param payload  附加信息
     */
    public record ToolEvent(String type, String toolCode, Map<String, Object> payload) {

    }

    public static void set(Context context) {
        HOLDER.set(context);
    }

    public static Context get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }

    /**
     * 推送事件，未绑定通道时静默忽略
     */
    public static void emit(String type, String toolCode, Map<String, Object> payload) {
        Context context = HOLDER.get();
        if (context != null && context.eventSink() != null) {
            context.eventSink().accept(new ToolEvent(type, toolCode, payload));
        }
    }

}
