package com.lucky.ai.rag.retrieve;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.lucky.ai.domain.AiDocument;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.enums.KbScopeType;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.rag.EmbeddingService;
import com.lucky.ai.vector.ChunkHit;
import com.lucky.ai.vector.VectorSpace;
import com.lucky.ai.vector.VectorStore;
import com.lucky.ai.vector.config.VectorProperties;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.satoken.utils.LoginHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
@Slf4j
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
     */
    public List<AiKnowledgeBase> visibleKnowledgeBases(Long kbId) {
        LambdaQueryWrapper<AiKnowledgeBase> wrapper = new LambdaQueryWrapper<AiKnowledgeBase>()
            .eq(AiKnowledgeBase::getStatus, "0")
            .eq(kbId != null, AiKnowledgeBase::getKbId, kbId)
            .orderByDesc(AiKnowledgeBase::getCreateTime);
        List<AiKnowledgeBase> all = knowledgeBaseMapper.selectList(wrapper);
        if (LoginHelper.isSuperAdmin()) {
            return all;
        }
        Long userId = LoginHelper.getUserId();
        Long deptId = LoginHelper.getDeptId();
        return all.stream().filter(kb -> visible(kb, userId, deptId)).toList();
    }

    private boolean visible(AiKnowledgeBase kb, Long userId, Long deptId) {
        KbScopeType scope = KbScopeType.ofNullable(kb.getScopeType());
        if (scope == null) {
            // 非法取值按最严格策略处理，避免脏数据把知识库放成全员可见
            log.warn("知识库可见范围取值非法，已按仅创建人处理：kbId={} scope={}", kb.getKbId(), kb.getScopeType());
            scope = KbScopeType.CREATOR;
        }
        return switch (scope) {
            case DEPT -> deptId != null && kb.getDeptIds() != null
                && Arrays.stream(kb.getDeptIds().split(","))
                .map(String::trim).anyMatch(id -> id.equals(String.valueOf(deptId)));
            case CREATOR -> Objects.equals(kb.getCreateBy(), userId);
            case ALL -> true;
        };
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
        Map<Long, String> kbNames = knowledgeBaseMapper.selectByIds(kbIds).stream()
            .collect(Collectors.toMap(AiKnowledgeBase::getKbId, AiKnowledgeBase::getKbName, (a, b) -> a));
        Map<Long, String> docNames = documentMapper.selectByIds(docIds).stream()
            .collect(Collectors.toMap(AiDocument::getDocId, AiDocument::getDocName, (a, b) -> a));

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
