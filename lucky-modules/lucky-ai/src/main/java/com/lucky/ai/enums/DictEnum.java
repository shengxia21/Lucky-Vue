package com.lucky.ai.enums;

/**
 * 字典枚举
 * <p>
 * 编码与展示标签与 {@code sys_dict_data} 中的 {@code ai_*} 字典一一对应：
 * 字典负责前端下拉与标签展示，枚举负责后端判断，避免裸字符串散落在业务代码里。
 * 取值匹配的公共逻辑在这里提供默认实现，各枚举只需声明取值与业务方法。
 *
 * @author lucky
 */
public interface DictEnum {

    /**
     * 字典编码
     */
    String getCode();

    /**
     * 展示标签
     */
    String getLabel();

    /**
     * 判断给定取值是否属于当前项
     *
     * @param code 字典取值
     * @return 是否匹配
     */
    default boolean is(String code) {
        return getCode().equals(code);
    }

}
