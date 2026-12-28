package com.lucky.ai.enums;

import com.lucky.common.core.exception.ServiceException;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 可授权资源类型
 * <p>
 * 与字典 {@code ai_resource_type} 对应。三种资源的管理权限仍由 {@code sys_menu.perms} 控制，
 * 这里管的是「谁可以使用某个具体资源」，两者并行不冲突：
 * 菜单权限决定能不能进页面，资源授权决定能不能用某个模型 / 智能体 / 知识库。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum ResourceGrantType implements DictEnum {

    /**
     * 模型
     */
    MODEL("model", "模型"),

    /**
     * 智能体
     */
    AGENT("agent", "智能体"),

    /**
     * 知识库
     */
    KB("kb", "知识库");

    private final String code;

    private final String label;

    public static ResourceGrantType of(String code) {
        return EnumUtils.of(ResourceGrantType.class, code, "资源类型");
    }

    public static ResourceGrantType ofNullable(String code) {
        return EnumUtils.ofNullable(ResourceGrantType.class, code);
    }


}
