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
public enum ResourceGrantType {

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
        if (code == null || code.isBlank()) {
            throw new ServiceException("资源类型不能为空");
        }
        ResourceGrantType type = ofNullable(code);
        if (type == null) {
            throw new ServiceException("资源类型取值非法：" + code);
        }
        return type;
    }

    public static ResourceGrantType ofNullable(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (ResourceGrantType type : values()) {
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
