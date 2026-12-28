package com.lucky.ai.enums;

import com.lucky.common.core.exception.ServiceException;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * AI 模型能力类型
 * <p>
 * 与字典 {@code ai_model_type} 一一对应：字典负责前端下拉与标签展示，
 * 枚举负责后端判断，避免 {@code "embedding"} 这类字面量散落在业务代码里。
 * <p>
 * 新增取值时必须同时改字典脚本，两侧不一致会导致前端选得出来、后端判不出来。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum AiModelType implements DictEnum {

    /**
     * 对话模型
     */
    CHAT("chat", "对话"),

    /**
     * 向量模型
     */
    EMBEDDING("embedding", "向量"),

    /**
     * 重排模型（规划中，当前无调用链）
     */
    RERANK("rerank", "重排"),

    /**
     * 绘图模型（规划中，当前无调用链）
     */
    IMAGE("image", "绘图");

    private final String code;

    private final String label;

    /**
     * 解析取值，非法值抛出异常，用于写入与入参校验
     *
     * @param code 字典取值
     * @return 模型类型
     */
    public static AiModelType of(String code) {
        return EnumUtils.of(AiModelType.class, code, "模型类型");
    }

    /**
     * 解析取值，非法值返回 null 交由调用方决策
     * <p>
     * 读取历史数据时应使用本方法：遇到未知类型由调用方决定放行还是拒绝，
     * 不能因为解析失败就默认按对话模型处理。
     *
     * @param code 字典取值
     * @return 模型类型，未知时返回 null
     */
    public static AiModelType ofNullable(String code) {
        return EnumUtils.ofNullable(AiModelType.class, code);
    }


}
