package com.lucky.common.vector.model;

/**
 * 检索命中的分片
 *
 * @param chunkId    分片ID
 * @param kbId       知识库ID
 * @param docId      文档ID
 * @param chunkIndex 分片序号
 * @param content    分片内容
 * @param score      相似度分数
 * @author lucky
 */
public record ChunkHit(
    long chunkId,
    long kbId,
    long docId,
    int chunkIndex,
    String content,
    double score
) {

}
