package com.lucky.common.ai.model;

import java.util.List;

/**
 * 一次向量化调用的结果
 *
 * @param vectors      与输入文本一一对应的向量
 * @param promptTokens 输入 Token
 * @param latencyMs    耗时（毫秒）
 * @author lucky
 */
public record EmbeddingResult(
    List<float[]> vectors,
    int promptTokens,
    long latencyMs
) {

}
