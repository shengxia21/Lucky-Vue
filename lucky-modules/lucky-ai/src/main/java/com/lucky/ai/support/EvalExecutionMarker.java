package com.lucky.ai.support;

/**
 * 评测执行标记
 * <p>
 * 评测会批量调用智能体，其中可能触发高风险工具。如果照常走人工审批，
 * 每一轮评测都会往审批中心塞一堆没人处理的单子，评审人还要去清理；
 * 更糟的是这些用例必然因为「工具没执行」而失败，淹没了真正的质量问题。
 * <p>
 * 因此评测期间打上这个标记，工具执行器看到后直接返回「评测环境跳过」，不生成审批单。
 * 放在 support 包是因为 {@code agent} 与 {@code eval} 都要用，放任何一边都会形成包间循环依赖。
 *
 * @author lucky
 */
public final class EvalExecutionMarker {

    private static final ThreadLocal<Boolean> ACTIVE = new ThreadLocal<>();

    private EvalExecutionMarker() {
    }

    /**
     * 标记当前线程处于评测执行中
     */
    public static void mark() {
        ACTIVE.set(Boolean.TRUE);
    }

    public static boolean isActive() {
        return Boolean.TRUE.equals(ACTIVE.get());
    }

    /**
     * 必须在 finally 中清理，线程池会复用线程
     */
    public static void clear() {
        ACTIVE.remove();
    }

}
