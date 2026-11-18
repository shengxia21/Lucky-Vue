package com.lucky.common.ai.model;

/**
 * 调用上下文持有者
 * <p>
 * 供无法直接走 {@link com.lucky.common.ai.gateway.AiGateway} 的链路使用：
 * LangChain4j 的 AiServices 需要传入模型实例，模型回调又发生在独立线程上，
 * 因此在发起调用的线程内绑定上下文，由包装后的模型在回调线程读取。
 * <p>
 * 用完必须调用 {@link #clear()}，避免线程池复用导致上下文串号。
 *
 * @author lucky
 */
public final class AiCallContextHolder {

    private static final ThreadLocal<AiCallContext> HOLDER = new ThreadLocal<>();

    private AiCallContextHolder() {
    }

    public static void set(AiCallContext context) {
        HOLDER.set(context);
    }

    public static AiCallContext get() {
        return HOLDER.get();
    }

    public static void clear() {
        HOLDER.remove();
    }

}
