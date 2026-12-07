package com.lucky.common.rag.retrieve;

/**
 * 融合后的检索分片
 * <p>
 * 只包含向量库里的字段，知识库与文档名称这类业务元数据由调用方回填，
 * 内核因此不依赖任何业务表。
 *
 * @param chunkId      分片ID
 * @param kbId         知识库ID
 * @param docId        文档ID
 * @param chunkIndex   分片序号
 * @param content      分片内容
 * @param score        融合后分数
 * @param vectorScore  向量相似度
 * @param keywordScore 关键词命中分
 * @author lucky
 */
public record RagChunk(
    long chunkId,
    long kbId,
    long docId,
    int chunkIndex,
    String content,
    double score,
    double vectorScore,
    double keywordScore
) {

}
