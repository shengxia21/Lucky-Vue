package com.lucky.ai.enums;

import com.lucky.common.core.exception.ServiceException;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 知识库可见范围
 * <p>
 * 与字典 {@code ai_kb_scope_type} 一一对应：字典负责前端下拉与标签展示，
 * 枚举负责后端判断，业务代码里不再出现裸字符串。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum KbScopeType implements DictEnum {

    /**
     * 全员可见
     */
    ALL("0", "全员可见"),

    /**
     * 仅指定部门可见
     */
    DEPT("1", "指定部门"),

    /**
     * 仅创建人可见
     */
    CREATOR("2", "仅创建人");

    private final String code;

    private final String label;

    /**
     * 解析取值：空值按全员可见处理，非法值抛出异常，用于写入与入参校验
     */
    public static KbScopeType of(String code) {
        KbScopeType type = ofNullable(code);
        if (type == null) {
            throw new ServiceException("知识库可见范围取值非法：" + code);
        }
        return type;
    }

    /**
     * 解析取值：空值按全员可见处理，非法值返回 null 交由调用方决策
     * <p>
     * 读取历史数据时应使用本方法：遇到非法值由调用方按最严格策略处理，
     * 不能因为解析失败就默认放行。
     */
    public static KbScopeType ofNullable(String code) {
        if (code == null || code.isBlank()) {
            return ALL;
        }
        for (KbScopeType type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        return null;
    }

}
