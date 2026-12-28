package com.lucky.common.agent.constant;

/**
 * 工具结果长度上限
 * <p>
 * 两套上限对应的场景不同，不要混用：
 * 执行器上限约束从外部拿到的原始响应，落库上限约束写进数据库与推给前端的长度。
 *
 * @author lucky
 */
public final class ToolResultLimits {

    /**
     * 执行器读取外部响应的上限，超出部分直接丢弃
     */
    public static final int EXECUTOR_MAX_LENGTH = 4000;

    /**
     * 落库与 SSE 推送的截断长度，过长内容只保留头部
     */
    public static final int RECORD_MAX_LENGTH = 2000;

    private ToolResultLimits() {
    }

}
