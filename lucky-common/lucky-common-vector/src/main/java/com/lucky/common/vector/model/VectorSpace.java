package com.lucky.common.vector.model;

import java.util.regex.Pattern;

/**
 * 向量空间
 * <p>
 * 一个 embedding 模型对应一个向量空间。不同模型即使维度相同，产出的向量也不可比较，
 * 因此集合按模型隔离，表内维度固定为该模型声明的维度，
 * 1024 维与 1536 维的模型可以同时存在。
 *
 * @param collection 集合名，即物理表名
 * @param dimension  该集合的向量维度
 * @author lucky
 */
public record VectorSpace(String collection, int dimension) {

    private static final Pattern NAME_PATTERN = Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_]*$");

    public VectorSpace {
        if (collection == null || !NAME_PATTERN.matcher(collection).matches()) {
            throw new IllegalArgumentException("向量集合名非法：" + collection);
        }
        if (dimension <= 0) {
            throw new IllegalArgumentException("向量维度非法：" + dimension);
        }
    }

    /**
     * 按模型生成向量空间，表名形如 {@code ai_chunk_m2200000000000000004}
     *
     * @param prefix    表名前缀
     * @param modelId   向量模型ID
     * @param dimension 模型声明的向量维度
     */
    public static VectorSpace of(String prefix, Long modelId, Integer dimension) {
        if (modelId == null) {
            throw new IllegalArgumentException("向量模型ID为空，无法定位向量空间");
        }
        if (dimension == null || dimension <= 0) {
            throw new IllegalArgumentException("向量模型缺少维度配置：" + modelId);
        }
        return new VectorSpace(prefix + "_m" + modelId, dimension);
    }

}
