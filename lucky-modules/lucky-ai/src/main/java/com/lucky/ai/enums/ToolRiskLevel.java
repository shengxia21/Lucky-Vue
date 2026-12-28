package com.lucky.ai.enums;

import com.lucky.common.core.exception.ServiceException;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 工具调用风险等级
 * <p>
 * 等级决定执行策略：低风险直接执行，中风险执行并留痕，高风险必须人工确认。
 * 与字典 {@code ai_tool_risk} 一一对应。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum ToolRiskLevel implements DictEnum {

    /**
     * 只读查询，直接执行
     */
    LOW("low", "低风险"),

    /**
     * 可回滚写操作，执行并记录
     */
    MEDIUM("medium", "中风险"),

    /**
     * 不可逆或对外发送，必须人工确认
     */
    HIGH("high", "高风险");

    private final String code;

    private final String label;

    public static ToolRiskLevel of(String code) {
        return EnumUtils.of(ToolRiskLevel.class, code, "工具风险等级");
    }

    public static ToolRiskLevel ofNullable(String code) {
        return EnumUtils.ofNullable(ToolRiskLevel.class, code);
    }

    /**
     * 是否需要人工确认
     */
    public boolean requireApproval() {
        return this == HIGH;
    }

}
