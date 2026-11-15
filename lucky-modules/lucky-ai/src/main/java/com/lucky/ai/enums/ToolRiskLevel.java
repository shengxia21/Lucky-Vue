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
public enum ToolRiskLevel {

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
        if (code == null || code.isBlank()) {
            throw new ServiceException("工具风险等级不能为空");
        }
        ToolRiskLevel level = ofNullable(code);
        if (level == null) {
            throw new ServiceException("工具风险等级取值非法：" + code);
        }
        return level;
    }

    public static ToolRiskLevel ofNullable(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (ToolRiskLevel level : values()) {
            if (level.code.equals(code)) {
                return level;
            }
        }
        return null;
    }

    /**
     * 是否需要人工确认
     */
    public boolean requireApproval() {
        return this == HIGH;
    }

}
