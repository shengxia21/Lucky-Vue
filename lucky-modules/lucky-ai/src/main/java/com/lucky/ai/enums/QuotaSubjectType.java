package com.lucky.ai.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 配额作用主体
 * <p>
 * 与字典 {@code ai_quota_subject} 对应。校验时按「用户 → 部门 → 全局」由具体到宽泛依次检查，
 * 任意一层超限就拒绝，保证部门额度不会被单个成员透支。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum QuotaSubjectType {

    /**
     * 整个平台共用额度
     */
    GLOBAL("global", "全局"),

    /**
     * 按部门限额
     */
    DEPT("dept", "部门"),

    /**
     * 按用户限额
     */
    USER("user", "用户");

    private final String code;

    private final String label;

    public static QuotaSubjectType ofNullable(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (QuotaSubjectType type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        return null;
    }

    public boolean is(String code) {
        return this.code.equals(code);
    }

}
