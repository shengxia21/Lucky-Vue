package com.lucky.common.ai.event;

/**
 * 工具调用过程事件类型
 * <p>
 * 作为 {@link SseEvents#TOOL} 事件 payload 中的 {@code type} 下发，
 * 前端据此把一次工具调用渲染成「调用工具 / 返回结果 / 转人工审批」三种步骤。
 *
 * @author lucky
 */
public final class ToolEventTypes {

    /**
     * 模型发起工具调用，尚未执行
     */
    public static final String CALL = "call";

    /**
     * 工具执行完毕，携带结果与耗时
     */
    public static final String RESULT = "result";

    /**
     * 高风险工具已生成审批单，等待人工确认
     */
    public static final String APPROVAL = "approval";

    private ToolEventTypes() {
    }

}
