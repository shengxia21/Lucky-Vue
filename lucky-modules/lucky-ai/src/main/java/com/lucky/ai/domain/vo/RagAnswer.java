package com.lucky.ai.domain.vo;

import java.util.List;

/**
 * RAG 问答结果
 *
 * @param answer     模型回答
 * @param references 引用分片
 * @author lucky
 */
public record RagAnswer(String answer, List<RetrievedChunk> references) {

}
