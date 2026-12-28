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
public enum GrantSubjectType implements DictEnum {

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
        return EnumUtils.of(GrantSubjectType.class, code, "授权对象类型");
    }

    public static GrantSubjectType ofNullable(String code) {
        return EnumUtils.ofNullable(GrantSubjectType.class, code);
    }


}
