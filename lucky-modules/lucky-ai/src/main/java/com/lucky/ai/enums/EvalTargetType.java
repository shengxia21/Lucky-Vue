package com.lucky.ai.enums;

import com.lucky.common.core.exception.ServiceException;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 评测目标类型
 * <p>
 * 与字典 {@code ai_eval_target} 对应。不同类型走不同的调用链路：
 * 通用对话只测模型，知识库问答额外考察召回，智能体还要看工具选择是否正确。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum EvalTargetType {

    /**
     * 知识库问答，考察检索与生成
     */
    RAG("rag", "知识库问答"),

    /**
     * 智能体，考察含工具调用的完整链路
     */
    AGENT("agent", "智能体"),

    /**
     * 通用对话，只测模型本身
     */
    CHAT("chat", "通用对话");

    private final String code;

    private final String label;

    public static EvalTargetType of(String code) {
        if (code == null || code.isBlank()) {
            throw new ServiceException("评测目标不能为空");
        }
        EvalTargetType type = ofNullable(code);
        if (type == null) {
            throw new ServiceException("评测目标取值非法：" + code);
        }
        return type;
    }

    public static EvalTargetType ofNullable(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (EvalTargetType type : values()) {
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
