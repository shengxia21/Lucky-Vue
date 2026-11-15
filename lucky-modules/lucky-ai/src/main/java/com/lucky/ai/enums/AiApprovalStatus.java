package com.lucky.ai.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * AI 工具调用审批状态
 * <p>
 * 与字典 {@code ai_approval_status} 一一对应。
 * 正常路径是 pending → approved → executed，人工拒绝落到 rejected，
 * 审批后执行异常落到 failed，两种情况都算终态。
 * <p>
 * 状态推进是单向的：只有 pending 允许审批，其余状态再提交审批应直接拒绝。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum AiApprovalStatus {

    /**
     * 待审批，高风险调用生成审批单后的初始状态
     */
    PENDING("pending", "待审批"),

    /**
     * 审批通过，等待执行
     */
    APPROVED("approved", "已通过"),

    /**
     * 人工拒绝，不再执行
     */
    REJECTED("rejected", "已拒绝"),

    /**
     * 审批后执行成功
     */
    EXECUTED("executed", "已执行"),

    /**
     * 审批后执行失败
     */
    FAILED("failed", "执行失败");

    private final String code;

    private final String label;

    /**
     * 解析取值，非法值返回 null 交由调用方决策
     * <p>
     * 读取历史数据时应使用本方法：遇到未知状态由调用方决定放行还是拒绝，
     * 不能因为解析失败就默认按待审批处理。
     *
     * @param code 字典取值
     * @return 审批状态，未知时返回 null
     */
    public static AiApprovalStatus ofNullable(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (AiApprovalStatus status : values()) {
            if (status.code.equals(code)) {
                return status;
            }
        }
        return null;
    }

    /**
     * 判断给定取值是否属于当前状态
     *
     * @param code 字典取值
     * @return 是否匹配
     */
    public boolean is(String code) {
        return this.code.equals(code);
    }

    /**
     * 是否为终态，终态不允许再次审批
     *
     * @return 是否已结束
     */
    public boolean isFinal() {
        return this != PENDING;
    }

}
