package com.lucky.common.vector.model;

/**
 * 待写入的分片向量
 *
 * @author lucky
 */
public record ChunkVector(
    long chunkId,
    long kbId,
    long docId,
    int chunkIndex,
    String content,
    int tokenCount,
    String meta,
    float[] embedding
) {

}
