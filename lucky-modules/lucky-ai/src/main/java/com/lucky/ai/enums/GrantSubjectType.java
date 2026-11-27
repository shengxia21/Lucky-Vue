package com.lucky.ai.enums;

import com.lucky.common.core.exception.ServiceException;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 授权对象类型
 * <p>
 * 与字典 {@code ai_grant_subject} 对应。以角色为主、用户为辅：
 * 角色便于批量维护，用户用于临时放开或个别场景。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum GrantSubjectType {

    /**
     * 角色
     */
    ROLE("role", "角色"),

    /**
     * 用户
     */
    USER("user", "用户");

    private final String code;

    private final String label;

    public static GrantSubjectType of(String code) {
        if (code == null || code.isBlank()) {
            throw new ServiceException("授权对象类型不能为空");
        }
        GrantSubjectType type = ofNullable(code);
        if (type == null) {
            throw new ServiceException("授权对象类型取值非法：" + code);
        }
        return type;
    }

    public static GrantSubjectType ofNullable(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (GrantSubjectType type : values()) {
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
