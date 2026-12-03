package com.lucky.ai.eval;

import java.math.BigDecimal;
import java.util.List;

/**
 * 被测目标的一次回答
 *
 * @param answer      回答正文
 * @param docIds      引用到的文档ID
 * @param docNames    引用到的文档名称
 * @param totalTokens 本次回答消耗的 Token 总数，链路拿不到时为 0
 * @param cost        本次回答的成本（元），按调用日志汇总，拿不到时为 0
 * @param error       调用失败原因，成功为 null
 * @author lucky
 */
public record EvalAnswer(
    String answer,
    List<String> docIds,
    List<String> docNames,
    int totalTokens,
    BigDecimal cost,
    String error
) {

    public static EvalAnswer failed(String error) {
        return new EvalAnswer("", List.of(), List.of(), 0, BigDecimal.ZERO, error);
    }

}
