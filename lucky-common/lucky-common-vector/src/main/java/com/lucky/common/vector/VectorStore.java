package com.lucky.common.vector;

import java.util.List;

/**
 * 向量存储 SPI
 * <p>
 * 一个 embedding 模型对应一个 {@link VectorSpace}，实现需保证同一 space 内向量维度一致。
 * 新增存储引擎只需实现本接口，并通过 {@code lucky.ai.vector.type} 做条件装配，业务层无需改动。
 * <p>
 * 两个能力约定：
 * <ul>
 *   <li>{@link #keywordSearch} 属可选能力。实现不支持全文/关键词检索时返回空列表即可，
 *       上层 RRF 融合会退化为纯向量召回，不会中断链路。</li>
 *   <li>{@link #ensureSpace} 必须幂等，允许在任意读写操作前被重复调用。</li>
 * </ul>
 *
 * @author lucky
 */
public interface VectorStore {

    /**
     * 确保集合存在（建表 / create_collection 与索引），实现需幂等
     */
    void ensureSpace(VectorSpace space);

    /**
     * 批量写入分片，同一文档重复写入前应先删除旧分片
     */
    void insertBatch(VectorSpace space, List<ChunkVector> chunks);

    /**
     * 按文档删除分片
     */
    int deleteByDoc(VectorSpace space, long docId);

    /**
     * 按知识库删除分片
     */
    int deleteByKb(VectorSpace space, long kbId);

    /**
     * 统计知识库下的分片数，用于重建后的一致性校验
     */
    int countByKb(VectorSpace space, long kbId);

    /**
     * 向量召回
     *
     * @param kbIds     可见知识库ID，不能为空，权限过滤在调用前已完成
     * @param embedding 查询向量
     * @param topK      召回数量
     */
    List<ChunkHit> vectorSearch(VectorSpace space, List<Long> kbIds, float[] embedding, int topK);

    /**
     * 关键词召回，可选能力，不支持时返回空列表
     * <p>
     * 入参是调用方抽取好的关键词列表，实现按命中任一关键词召回，
     * 命中关键词越多排名越靠前；不要假设传入的是整句查询。
     *
     * @param space    向量空间
     * @param kbIds    可见知识库ID，不能为空，权限过滤在调用前已完成
     * @param keywords 关键词列表，不能为空
     * @param topK     召回数量
     */
    List<ChunkHit> keywordSearch(VectorSpace space, List<Long> kbIds, List<String> keywords, int topK);

}
