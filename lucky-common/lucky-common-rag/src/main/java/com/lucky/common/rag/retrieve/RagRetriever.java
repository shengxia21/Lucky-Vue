package com.lucky.common.rag.retrieve;

import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.vector.ChunkHit;
import com.lucky.common.vector.VectorStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 混合检索器
 * <p>
 * 两条召回路径：向量召回负责语义相近，关键词召回负责专有名词与数字精确命中，
 * 再用 RRF（倒数排名融合）合并。权限过滤在检索前完成，避免先取后筛导致召回缺失。
 * <p>
 * 本类只依赖 {@link VectorStore} 与 {@link EmbeddingProvider} 两个抽象，
 * 知识库可见范围、名称回填等业务语义由调用方处理。
 *
 * @author lucky
 */
@Slf4j
public class RagRetriever {

    /**
     * RRF 平滑参数，取经验值
     */
    private static final int RRF_K = 60;

    private final VectorStore vectorStore;

    private final ObjectProvider<EmbeddingProvider> embeddingProvider;

    public RagRetriever(VectorStore vectorStore, ObjectProvider<EmbeddingProvider> embeddingProvider) {
        this.vectorStore = vectorStore;
        this.embeddingProvider = embeddingProvider;
    }

    /**
     * 检索
     *
     * @param query  查询文本
     * @param topK   返回条数
     * @param scopes 检索范围，按向量模型分组，不能为空
     */
    public List<RagChunk> retrieve(String query, int topK, List<RetrievalScope> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return List.of();
        }
        EmbeddingProvider provider = embeddingProvider.getIfAvailable();
        if (provider == null) {
            throw new ServiceException("未提供向量化实现，无法执行检索");
        }

        int recallSize = Math.max(topK * 4, 20);
        List<ChunkHit> vectorHits = new ArrayList<>();
        List<ChunkHit> keywordHits = new ArrayList<>();

        for (RetrievalScope scope : scopes) {
            float[] queryVector = provider.embed(scope.embeddingModelId(), query);
            vectorHits.addAll(vectorStore.vectorSearch(scope.space(), scope.kbIds(), queryVector, recallSize));
            keywordHits.addAll(vectorStore.keywordSearch(scope.space(), scope.kbIds(), query, recallSize));
        }

        return fuse(vectorHits, keywordHits, topK);
    }

    /**
     * RRF 融合：两个召回列表分别按下标计分，累加后排序
     */
    private List<RagChunk> fuse(List<ChunkHit> vectorHits, List<ChunkHit> keywordHits, int topK) {
        Map<Long, ChunkHit> hitMap = new HashMap<>();
        Map<Long, Double> scoreMap = new HashMap<>();
        Map<Long, Double> vectorScoreMap = new HashMap<>();
        Set<Long> keywordHitIds = new LinkedHashSet<>();

        for (int i = 0; i < vectorHits.size(); i++) {
            ChunkHit hit = vectorHits.get(i);
            hitMap.putIfAbsent(hit.chunkId(), hit);
            scoreMap.merge(hit.chunkId(), 1.0 / (RRF_K + i + 1), Double::sum);
            vectorScoreMap.merge(hit.chunkId(), hit.score(), Math::max);
        }
        for (int i = 0; i < keywordHits.size(); i++) {
            ChunkHit hit = keywordHits.get(i);
            hitMap.putIfAbsent(hit.chunkId(), hit);
            scoreMap.merge(hit.chunkId(), 1.0 / (RRF_K + i + 1), Double::sum);
            keywordHitIds.add(hit.chunkId());
        }

        List<Long> topIds = scoreMap.entrySet().stream()
            .sorted(Map.Entry.<Long, Double>comparingByValue().reversed())
            .limit(topK)
            .map(Map.Entry::getKey)
            .toList();
        if (topIds.isEmpty()) {
            return List.of();
        }

        return topIds.stream().map(id -> {
            ChunkHit hit = hitMap.get(id);
            return new RagChunk(
                hit.chunkId(), hit.kbId(), hit.docId(), hit.chunkIndex(), hit.content(),
                scoreMap.get(id), vectorScoreMap.getOrDefault(id, 0.0),
                keywordHitIds.contains(id) ? 1.0 : 0.0
            );
        }).toList();
    }

}
