package com.lucky.ai.eval;

import java.math.BigDecimal;
import java.util.List;

/**
 * 单条用例的评分结果
 *
 * @param passed       是否通过
 * @param score        得分（0-100）
 * @param hitKeywords  命中的期望关键词
 * @param missKeywords 未命中的期望关键词
 * @param forbidHits   命中的禁止词
 * @param hitDocIds    命中的期望文档
 * @author lucky
 */
public record EvalScore(
    boolean passed,
    BigDecimal score,
    List<String> hitKeywords,
    List<String> missKeywords,
    List<String> forbidHits,
    List<String> hitDocIds
) {

}
