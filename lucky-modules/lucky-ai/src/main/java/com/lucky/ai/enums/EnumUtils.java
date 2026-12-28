package com.lucky.ai.enums;

import com.lucky.common.core.exception.ServiceException;

/**
 * 字典枚举解析工具
 * <p>
 * 十多个字典枚举原先各自手写一遍遍历解析与判空提示，占掉每个枚举近一半代码；
 * 统一到这里后，枚举只需保留一行委托与自身的业务方法。
 *
 * @author lucky
 */
public final class EnumUtils {

    private EnumUtils() {
    }

    /**
     * 按编码解析枚举，空值或未知编码返回 null 交由调用方决策
     * <p>
     * 读取历史数据时应使用本方法：遇到未知取值由调用方决定放行还是拒绝，
     * 不能因为解析失败就默认按某个取值处理。
     */
    public static <E extends Enum<E> & DictEnum> E ofNullable(Class<E> type, String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (E item : type.getEnumConstants()) {
            if (item.getCode().equals(code)) {
                return item;
            }
        }
        return null;
    }

    /**
     * 按编码解析枚举，空值或未知编码抛出带字段名的业务异常，用于写入与入参校验
     *
     * @param type 枚举类型
     * @param code 字典取值
     * @param name 字段名称（如「模型类型」），用于拼接可读提示
     */
    public static <E extends Enum<E> & DictEnum> E of(Class<E> type, String code, String name) {
        if (code == null || code.isBlank()) {
            throw new ServiceException(name + "不能为空");
        }
        E item = ofNullable(type, code);
        if (item == null) {
            throw new ServiceException(name + "取值非法：" + code);
        }
        return item;
    }

}
