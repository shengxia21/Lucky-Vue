package com.lucky.ai.rag.retrieve;

import com.lucky.ai.support.AiRetrievalConstants;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.domain.vo.RetrievedChunk;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.knowledge.KbAccessService;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.rag.retrieve.RagChunk;
import com.lucky.common.rag.retrieve.RagRetriever;
import com.lucky.common.rag.retrieve.RetrievalScope;
import com.lucky.common.vector.model.VectorSpace;
import com.lucky.common.vector.config.VectorProperties;
import com.lucky.ai.config.ConditionalOnAiEnabled;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 混合检索器
 * <p>
 * 业务侧只负责两件内核不知道的事：可见知识库范围、分片所属的知识库与文档名称。
 * 召回与 RRF 融合由 {@link RagRetriever} 完成，保证检索算法只有一份实现。
 * <p>
 * 权限过滤在检索前完成，避免先取后筛导致召回缺失。
 *
 * @author lucky
 */
@ConditionalOnAiEnabled
@Service
@RequiredArgsConstructor
public class HybridRetriever {

    private final AiKnowledgeBaseMapper knowledgeBaseMapper;
    private final AiDocumentMapper documentMapper;
    private final RagRetriever ragRetriever;
    private final VectorProperties vectorProperties;
    private final KbAccessService kbAccessService;

    /**
     * 按当前用户可见范围检索
     * <p>
     * 指定了知识库却不可见或未授权、或者没有任何可用知识库时直接抛出业务异常，向调用方说明原因；
     * 智能体绑定多个知识库的场景请使用 {@link #retrieveIn(String, int, Collection)}。
     *
     * @param query 查询文本
     * @param topK  返回条数
     * @param kbId  指定知识库，为空时检索全部可见知识库
     */
    public List<RetrievedChunk> retrieveVisible(String query, int topK, Long kbId) {
        List<AiKnowledgeBase> kbs = visibleKnowledgeBases(kbId);
        if (kbs.isEmpty()) {
            // 指定了知识库却召回不到，多半是被可见范围或资源授权挡了，
            // 直接说清楚，避免用户以为文档没上传
            if (kbId != null) {
                throw new ServiceException("知识库不存在，或你没有使用该知识库的权限");
            }
            throw new ServiceException("没有可用的知识库，请先创建并上传文档");
        }
        return retrieveFrom(query, topK, kbs);
    }

    /**
     * 按指定知识库集合检索
     * <p>
     * 用于智能体绑定多个知识库的场景：所有指定知识库都参与检索，仍按当前用户可见范围与资源授权过滤；
     * 绑定范围为空或全部不可访问时返回空结果，不抛异常、不中断智能体对话。
     *
     * @param query 查询文本
     * @param topK  返回条数
     * @param kbIds 指定知识库ID集合
     */
    public List<RetrievedChunk> retrieveIn(String query, int topK, Collection<Long> kbIds) {
        List<Long> ids = kbIds == null ? List.of() : kbIds.stream()
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        List<AiKnowledgeBase> kbs = kbAccessService.visibleKnowledgeBases(ids);
        if (kbs.isEmpty()) {
            return List.of();
        }
        return retrieveFrom(query, topK, kbs);
    }

    private List<RetrievedChunk> retrieveFrom(String query, int topK, List<AiKnowledgeBase> kbs) {
        int effectiveTopK = resolveTopK(topK, kbs);
        // 一个向量模型对应一个向量空间，表内维度由模型声明，因此必须按模型分组检索
        Map<Long, List<AiKnowledgeBase>> modelGroups = kbs.stream()
            .filter(kb -> kb.getEmbeddingModelId() != null)
            .collect(Collectors.groupingBy(
                AiKnowledgeBase::getEmbeddingModelId,
                LinkedHashMap::new,
                Collectors.toList()
            ));

        List<RetrievalScope> scopes = new ArrayList<>(modelGroups.size());
        for (Map.Entry<Long, List<AiKnowledgeBase>> entry : modelGroups.entrySet()) {
            List<AiKnowledgeBase> group = entry.getValue();
            VectorSpace space = spaceOf(entry.getKey(), group.get(0).getDimension());
            List<Long> groupKbIds = group.stream().map(AiKnowledgeBase::getKbId).toList();
            scopes.add(new RetrievalScope(entry.getKey(), space, groupKbIds));
        }

        return enrich(ragRetriever.retrieve(query, effectiveTopK, scopes));
    }

    /**
     * 归一化召回条数：取请求值、知识库配置与默认值的较大者，多库取最大配置并限制在系统上限内
     * <p>
     * 知识库上配置的召回数量必须真正参与检索；调用方显式要求更多时以调用方为准，最终不超过上限。
     */
    private int resolveTopK(int requestedTopK, List<AiKnowledgeBase> kbs) {
        int base = requestedTopK > 0 ? requestedTopK : AiRetrievalConstants.DEFAULT_TOP_K;
        int kbTopK = kbs.stream()
            .map(AiKnowledgeBase::getTopK)
            .filter(Objects::nonNull)
            .mapToInt(Integer::intValue)
            .max()
            .orElse(AiRetrievalConstants.DEFAULT_TOP_K);
        return Math.min(Math.max(base, kbTopK), AiRetrievalConstants.MAX_TOP_K);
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
     * 计算当前用户可访问的知识库
     * <p>
     * 可见范围与资源授权两道闸门统一由 {@link KbAccessService} 计算，
     * 检索、问答、下拉共用同一口径，避免"检索过滤了、列表没过滤"。
     *
     * @param kbId 指定知识库，为空时返回全部可访问知识库
     */
    public List<AiKnowledgeBase> visibleKnowledgeBases(Long kbId) {
        return kbAccessService.visibleKnowledgeBases(kbId);
    }

    /**
     * 回填知识库与文档名称，同时转换为前端与提示词使用的结构
     */
    private List<RetrievedChunk> enrich(List<RagChunk> chunks) {
        if (chunks.isEmpty()) {
            return List.of();
        }
        Set<Long> kbIds = chunks.stream().map(RagChunk::kbId).collect(Collectors.toSet());
        Set<Long> docIds = chunks.stream().map(RagChunk::docId).collect(Collectors.toSet());
        Map<Long, String> kbNames = knowledgeBaseMapper.selectKbNameMap(kbIds);
        Map<Long, String> docNames = documentMapper.selectDocNameMap(docIds);

        return chunks.stream().map(chunk -> new RetrievedChunk(
            chunk.chunkId(), chunk.kbId(), kbNames.getOrDefault(chunk.kbId(), ""),
            chunk.docId(), docNames.getOrDefault(chunk.docId(), ""),
            chunk.chunkIndex(), chunk.content(), chunk.score(),
            chunk.vectorScore(), chunk.keywordScore()
        )).toList();
    }

}
