package com.lucky.common.rag.retrieve;

import com.lucky.common.rag.spi.EmbeddingProvider;

import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.vector.model.ChunkHit;
import com.lucky.common.vector.spi.VectorStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 混合检索器
 * <p>
 * 两条召回路径：向量召回负责语义相近，关键词召回负责专有名词与数字精确命中
 * （查询先经 {@link KeywordExtractor} 抽取关键词，再把关键词列表交给存储层），
 * 再用 RRF（倒数排名融合）合并。每个 scope 各自按内部排名融合后再合并，
 * 避免跨 scope 拼接稀释排名。权限过滤在检索前完成，避免先取后筛导致召回缺失。
 * <p>
 * 本类只依赖 {@link VectorStore} 与 {@link EmbeddingProvider} 两个抽象，
 * 知识库可见范围、名称回填等业务语义由调用方处理。
 *
 * @author lucky
 */
@Slf4j
public class RagRetriever {

    /**
     * 召回放大倍数：向量与关键词各召回更多候选后再融合，提高最终 TopK 的多样性
     */
    private static final int RECALL_MULTIPLIER = 4;

    /**
     * 召回候选下限，避免小 topK 时候选过少导致融合无意义
     */
    private static final int MIN_RECALL_SIZE = 20;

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
        if (scopes == null || scopes.isEmpty() || topK <= 0) {
            return List.of();
        }
        EmbeddingProvider provider = embeddingProvider.getIfAvailable();
        if (provider == null) {
            throw new ServiceException("未提供向量化实现，无法执行检索");
        }

        List<String> keywords = KeywordExtractor.extract(query);
        int recallSize = Math.max(topK * RECALL_MULTIPLIER, MIN_RECALL_SIZE);
        // 多个 scope 对应不同的向量空间，排名必须先在各自空间内计算再合并，
        // 直接把各 scope 的召回结果拼成一个列表再用同一下标计分会让后续 scope 的排名被稀释
        Map<Long, RagChunk> merged = new LinkedHashMap<>();
        for (RetrievalScope scope : scopes) {
            float[] queryVector = provider.embed(scope.embeddingModelId(), query);
            List<ChunkHit> vectorHits = vectorStore.vectorSearch(
                scope.space(), scope.kbIds(), queryVector, recallSize);
            List<ChunkHit> keywordHits = keywords.isEmpty()
                ? List.of()
                : vectorStore.keywordSearch(scope.space(), scope.kbIds(), keywords, recallSize);
            for (RagChunk chunk : fuse(vectorHits, keywordHits, topK)) {
                merged.merge(chunk.chunkId(), chunk, RagRetriever::mergeScopes);
            }
        }
        return merged.values().stream()
            .sorted(Comparator.comparingDouble(RagChunk::score).reversed()
                .thenComparingLong(RagChunk::chunkId))
            .limit(topK)
            .toList();
    }

    /**
     * 合并同一分片在多个 scope 中的融合结果：得分累加，向量与关键词命中标记取高
     */
    private static RagChunk mergeScopes(RagChunk left, RagChunk right) {
        return new RagChunk(
            left.chunkId(), left.kbId(), left.docId(), left.chunkIndex(), left.content(),
            left.score() + right.score(),
            Math.max(left.vectorScore(), right.vectorScore()),
            Math.max(left.keywordScore(), right.keywordScore())
        );
    }

    /**
     * 单个 scope 内的 RRF 融合：两个召回列表分别按各自下标计分，累加后取前 topK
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
