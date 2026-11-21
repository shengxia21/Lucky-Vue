package com.lucky.ai.eval;

import java.util.List;

/**
 * 被测目标的一次回答
 *
 * @param answer           回答正文
 * @param docIds           引用到的文档ID
 * @param docNames         引用到的文档名称
 * @param promptTokens     输入 Token，链路拿不到时为 0
 * @param completionTokens 输出 Token，链路拿不到时为 0
 * @param error            调用失败原因，成功为 null
 * @author lucky
 */
public record EvalAnswer(
    String answer,
    List<String> docIds,
    List<String> docNames,
    int promptTokens,
    int completionTokens,
    String error
) {

    public static EvalAnswer failed(String error) {
        return new EvalAnswer("", List.of(), List.of(), 0, 0, error);
    }

}
