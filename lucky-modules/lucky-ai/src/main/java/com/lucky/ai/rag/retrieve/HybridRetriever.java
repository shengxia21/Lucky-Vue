package com.lucky.ai.rag.retrieve;

import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.rag.EmbeddingService;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.support.KbVisibilityScope;
import com.lucky.ai.support.ResourceGrantChecker;
import com.lucky.ai.vector.ChunkHit;
import com.lucky.ai.vector.VectorSpace;
import com.lucky.ai.vector.VectorStore;
import com.lucky.ai.vector.config.VectorProperties;
import com.lucky.common.core.exception.ServiceException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 混合检索器
 * <p>
 * 两条召回路径：向量召回负责语义相近，关键词召回负责专有名词与数字精确命中，
 * 再用 RRF（倒数排名融合）合并。权限过滤在检索前完成，避免先取后筛导致召回缺失。
 *
 * @author lucky
 */
@Service
@RequiredArgsConstructor
public class HybridRetriever {

    /**
     * RRF 平滑参数，取经验值
     */
    private static final int RRF_K = 60;

    private final AiKnowledgeBaseMapper knowledgeBaseMapper;
    private final AiDocumentMapper documentMapper;
    private final VectorStore vectorStore;
    private final VectorProperties vectorProperties;
    private final EmbeddingService embeddingService;
    private final ResourceGrantChecker resourceGrantChecker;

    /**
     * 检索
     *
     * @param query 查询文本
     * @param topK  返回条数
     * @param kbId  指定知识库，为空时检索全部可见知识库
     */
    public List<RetrievedChunk> retrieve(String query, int topK, Long kbId) {
        List<AiKnowledgeBase> kbs = visibleKnowledgeBases(kbId);
        if (kbs.isEmpty()) {
            throw new ServiceException("没有可用的知识库，请先创建并上传文档");
        }

        int recallSize = Math.max(topK * 4, 20);
        List<ChunkHit> vectorHits = new ArrayList<>();
        List<ChunkHit> keywordHits = new ArrayList<>();

        // 一个向量模型对应一个向量空间，表内维度由模型声明，因此必须按模型分组检索
        Map<Long, List<AiKnowledgeBase>> modelGroups = kbs.stream()
            .filter(kb -> kb.getEmbeddingModelId() != null)
            .collect(Collectors.groupingBy(
                AiKnowledgeBase::getEmbeddingModelId,
                LinkedHashMap::new,
                Collectors.toList()
            ));

        for (Map.Entry<Long, List<AiKnowledgeBase>> entry : modelGroups.entrySet()) {
            List<AiKnowledgeBase> group = entry.getValue();
            VectorSpace space = spaceOf(entry.getKey(), group.get(0).getDimension());
            List<Long> kbIds = group.stream().map(AiKnowledgeBase::getKbId).toList();
            float[] queryVector = embeddingService.embed(entry.getKey(), query);
            vectorHits.addAll(vectorStore.vectorSearch(space, kbIds, queryVector, recallSize));
            keywordHits.addAll(vectorStore.keywordSearch(space, kbIds, query, recallSize));
        }

        return fuse(vectorHits, keywordHits, topK);
    }

    /**
     * 定位知识库所属的向量空间，维度缺失时直接报错，避免拿着错误的维度去查空表
     */
    private VectorSpace spaceOf(Long modelId, Integer dimension) {
        try {
            return VectorSpace.of(vectorProperties.getTable(), modelId, dimension);
        } catch (IllegalArgumentException e) {
            throw new ServiceException("知识库缺少向量维度配置，请检查向量模型：" + modelId);
        }
    }

    /**
     * 计算当前用户可见的知识库
     * <p>
     * 条件由 {@link AiKnowledgeBaseMapper} 统一维护，与知识库列表页共用同一段 SQL，
     * 避免"检索过滤了、列表没过滤"的口径分裂。
     *
     * @param kbId 指定知识库，为空时返回全部可见知识库
     */
    public List<AiKnowledgeBase> visibleKnowledgeBases(Long kbId) {
        List<AiKnowledgeBase> visible = knowledgeBaseMapper.selectVisibleKbList(kbId, KbVisibilityScope.current());
        if (visible.isEmpty()) {
            return visible;
        }
        // 可见范围（全员/部门/创建人）与资源授权是两道独立闸门，取交集
        Set<Long> granted = resourceGrantChecker.filterAccessible(ResourceGrantType.KB,
            visible.stream().map(AiKnowledgeBase::getKbId).toList());
        return visible.stream().filter(kb -> granted.contains(kb.getKbId())).toList();
    }

    /**
     * RRF 融合：两个召回列表分别按下标计分，累加后排序
     */
    private List<RetrievedChunk> fuse(List<ChunkHit> vectorHits, List<ChunkHit> keywordHits, int topK) {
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

        Set<Long> kbIds = topIds.stream().map(id -> hitMap.get(id).kbId()).collect(Collectors.toSet());
        Set<Long> docIds = topIds.stream().map(id -> hitMap.get(id).docId()).collect(Collectors.toSet());
        Map<Long, String> kbNames = knowledgeBaseMapper.selectKbNameMap(kbIds);
        Map<Long, String> docNames = documentMapper.selectDocNameMap(docIds);

        return topIds.stream().map(id -> {
            ChunkHit hit = hitMap.get(id);
            return new RetrievedChunk(
                hit.chunkId(), hit.kbId(), kbNames.getOrDefault(hit.kbId(), ""),
                hit.docId(), docNames.getOrDefault(hit.docId(), ""),
                hit.chunkIndex(), hit.content(), scoreMap.get(id),
                vectorScoreMap.getOrDefault(id, 0.0),
                keywordHitIds.contains(id) ? 1.0 : 0.0
            );
        }).toList();
    }

}
