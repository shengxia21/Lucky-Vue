package com.lucky.common.rag.retrieve;

import com.lucky.common.vector.model.VectorSpace;

import java.util.List;

/**
 * 一次检索的范围
 * <p>
 * 一个向量模型对应一个向量空间，因此范围按模型分组：同一模型下的多个知识库
 * 可以在一次查询里合并召回，不同模型的向量不可比较，必须分开召回后再融合。
 *
 * @param embeddingModelId 向量模型ID
 * @param space            该模型的向量空间
 * @param kbIds            本次可见的知识库ID，权限过滤必须在构造前完成
 * @author lucky
 */
public record RetrievalScope(Long embeddingModelId, VectorSpace space, List<Long> kbIds) {

}
