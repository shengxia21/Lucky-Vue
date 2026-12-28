package com.lucky.common.ai.runtime;

/**
 * 当前线程绑定的对话执行句柄
 * <p>
 * 智能体由 AiServices 驱动，调用链路上没有入口可以逐层传入 {@link ChatExecution}，
 * 因此由发起方在执行线程绑定，模型包装层（{@link MeteredStreamingChatModel}、
 * {@link FailoverStreamingChatModel}）在发起每轮请求与转发每个回调前读取并检查取消。
 * <p>
 * 回调线程由上下文传播器恢复，绑定线程用完必须清理，避免线程池复用串号。
 *
 * @author lucky
 */
public final class ChatExecutionHolder {

    private static final ThreadLocal<ChatExecution> HOLDER = new ThreadLocal<>();

    private ChatExecutionHolder() {
    }

    /**
     * 绑定执行句柄，传 null 等价于清理
     */
    public static void set(ChatExecution execution) {
        if (execution == null) {
            HOLDER.remove();
        } else {
            HOLDER.set(execution);
        }
    }

    /**
     * 读取当前线程绑定的执行句柄，未绑定时返回 null
     */
    public static ChatExecution get() {
        return HOLDER.get();
    }

    /**
     * 清理当前线程绑定
     */
    public static void clear() {
        HOLDER.remove();
    }

}
