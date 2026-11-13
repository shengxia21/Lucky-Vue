package com.lucky.ai.rag.retrieve;

/**
 * 检索到的分片
 *
 * @param chunkId      分片ID
 * @param kbId         知识库ID
 * @param kbName       知识库名称
 * @param docId        文档ID
 * @param docName      文档名称
 * @param chunkIndex   分片序号
 * @param content      分片内容
 * @param score        融合后分数
 * @param vectorScore  向量相似度
 * @param keywordScore 关键词命中分
 * @author lucky
 */
public record RetrievedChunk(
    long chunkId,
    long kbId,
    String kbName,
    long docId,
    String docName,
    int chunkIndex,
    String content,
    double score,
    double vectorScore,
    double keywordScore
) {

}
