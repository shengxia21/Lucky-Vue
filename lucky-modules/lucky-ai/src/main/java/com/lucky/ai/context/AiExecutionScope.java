package com.lucky.ai.context;

import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiCallContextHolder;
import com.lucky.common.ai.runtime.ChatExecution;
import com.lucky.common.ai.runtime.ChatExecutionHolder;

/**
 * 一次 AI 执行的线程上下文作用域
 * <p>
 * 调用上下文、工具执行上下文、执行句柄与评测标记都是 ThreadLocal。原先每个入口各写一套
 * set / finally clear，手写容易漏清或漏恢复：线程池复用线程时，上一个请求的身份、工具事件通道、
 * 评测标记与执行句柄会串给下一个任务。
 * <p>
 * 用 try-with-resources 打开作用域：进入时覆盖传入的维度，退出时恢复进入前的值（原先为空则清理）。
 * 传入 null 的维度表示不改动该维度，便于只绑定其中一项。
 *
 * @author lucky
 */
public final class AiExecutionScope implements AutoCloseable {

    private final AiCallContext previousCallContext;

    private final ToolExecutionContext.Context previousToolContext;

    private final ChatExecution previousExecution;

    private final boolean previousEvalActive;

    private AiExecutionScope(AiCallContext callContext, ToolExecutionContext.Context toolContext,
                             ChatExecution execution, boolean evalMarker) {
        this.previousCallContext = AiCallContextHolder.get();
        this.previousToolContext = ToolExecutionContext.get();
        this.previousExecution = ChatExecutionHolder.get();
        this.previousEvalActive = EvalExecutionMarker.isActive();
        if (callContext != null) {
            AiCallContextHolder.set(callContext);
        }
        if (toolContext != null) {
            ToolExecutionContext.set(toolContext);
        }
        if (execution != null) {
            ChatExecutionHolder.set(execution);
        }
        if (evalMarker) {
            EvalExecutionMarker.mark();
        }
    }

    /**
     * 只绑定调用上下文
     */
    public static AiExecutionScope open(AiCallContext callContext) {
        return new AiExecutionScope(callContext, null, null, false);
    }

    /**
     * 只标记当前线程处于评测执行中
     */
    public static AiExecutionScope openEval() {
        return new AiExecutionScope(null, null, null, true);
    }

    /**
     * 绑定调用上下文、工具执行上下文与执行句柄（评测标记保持原样）
     */
    public static AiExecutionScope open(AiCallContext callContext, ToolExecutionContext.Context toolContext,
                                        ChatExecution execution) {
        return new AiExecutionScope(callContext, toolContext, execution, false);
    }

    @Override
    public void close() {
        if (previousCallContext == null) {
            AiCallContextHolder.clear();
        } else {
            AiCallContextHolder.set(previousCallContext);
        }
        if (previousToolContext == null) {
            ToolExecutionContext.clear();
        } else {
            ToolExecutionContext.set(previousToolContext);
        }
        ChatExecutionHolder.set(previousExecution);
        if (previousEvalActive) {
            EvalExecutionMarker.mark();
        } else {
            EvalExecutionMarker.clear();
        }
    }

}
