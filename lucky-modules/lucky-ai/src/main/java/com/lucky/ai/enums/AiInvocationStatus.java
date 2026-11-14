package com.lucky.ai.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * AI 调用结果状态
 * <p>
 * 与字典 {@code ai_invocation_status} 一一对应（0 成功 / 1 失败）。
 * 注意它与 {@code SystemConstants.NORMAL / DISABLE}（正常 / 停用）是两套语义，
 * 不要互相替代，否则日志页的"成功"会被读成"正常"。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum AiInvocationStatus {

    /**
     * 调用成功
     */
    SUCCESS("0", "成功"),

    /**
     * 调用失败
     */
    FAILURE("1", "失败");

    private final String code;

    private final String label;

    /**
     * 按调用结果映射状态
     *
     * @param success 是否成功
     * @return 调用状态
     */
    public static AiInvocationStatus of(boolean success) {
        return success ? SUCCESS : FAILURE;
    }

    /**
     * 解析取值，非法值返回 null
     *
     * @param code 字典取值
     * @return 调用状态，未知时返回 null
     */
    public static AiInvocationStatus ofNullable(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (AiInvocationStatus status : values()) {
            if (status.code.equals(code)) {
                return status;
            }
        }
        return null;
    }

}
