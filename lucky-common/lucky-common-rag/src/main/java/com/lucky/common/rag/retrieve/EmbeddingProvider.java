package com.lucky.common.rag.retrieve;

/**
 * 向量化能力 SPI
 * <p>
 * 内核只关心「模型ID + 文本 → 向量」，模型配置怎么解析、调用怎么计量
 * 由业务侧实现，通常落到统一的模型网关上。
 *
 * @author lucky
 */
@FunctionalInterface
public interface EmbeddingProvider {

    /**
     * 单条文本向量化
     *
     * @param modelId 向量模型ID
     * @param text    待向量化文本
     * @return 向量
     */
    float[] embed(Long modelId, String text);

}
