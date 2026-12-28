package com.lucky.ai.service.impl;

import com.lucky.ai.support.AiRetrievalConstants;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiDocument;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.domain.AiModel;
import com.lucky.ai.domain.bo.AiKnowledgeBaseBo;
import com.lucky.ai.domain.vo.AiKnowledgeBaseVo;
import com.lucky.ai.enums.AiModelType;
import com.lucky.ai.enums.KbScopeType;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.common.rag.storage.DocumentStorage;
import com.lucky.ai.service.IAiKnowledgeBaseService;
import com.lucky.ai.knowledge.KbAccessService;
import com.lucky.ai.support.KbSupport;
import com.lucky.ai.support.RowFillers;
import com.lucky.ai.context.KbVisibilityScope;
import com.lucky.common.vector.model.VectorSpace;
import com.lucky.common.vector.spi.VectorStore;
import com.lucky.common.vector.config.VectorProperties;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.ai.config.ConditionalOnAiEnabled;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AI 知识库服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiKnowledgeBaseServiceImpl implements IAiKnowledgeBaseService {

    private final AiKnowledgeBaseMapper knowledgeBaseMapper;
    private final AiDocumentMapper documentMapper;
    private final AiModelMapper modelMapper;
    private final DocumentStorage documentStorage;
    private final VectorStore vectorStore;
    private final VectorProperties vectorProperties;
    private final KbAccessService kbAccessService;

    @Override
    public PageResult<AiKnowledgeBaseVo> queryPage(AiKnowledgeBaseBo bo, PageQuery pageQuery) {
        Page<AiKnowledgeBaseVo> page = knowledgeBaseMapper.selectPageKbList(
            pageQuery.build(), bo, KbVisibilityScope.current());
        fillModelName(page.getRecords());
        fillDocCount(page.getRecords());
        fillGrantInfo(page.getRecords());
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiKnowledgeBaseVo> queryList() {
        List<AiKnowledgeBaseVo> list = knowledgeBaseMapper.selectKbList(KbVisibilityScope.current());
        fillModelName(list);
        fillGrantInfo(list);
        return list;
    }

    @Override
    public List<AiKnowledgeBaseVo> queryUsableList() {
        // 消费侧：可见范围与资源授权取交集，没被授权的知识库不出现在下拉里
        List<AiKnowledgeBaseVo> list = queryList();
        if (list.isEmpty()) {
            return list;
        }
        return RowFillers.keepAccessible(list, AiKnowledgeBaseVo::getKbId, kbAccessService::accessibleIds);
    }

    @Override
    public AiKnowledgeBaseVo queryById(Long kbId) {
        return knowledgeBaseMapper.selectVisibleKbVoById(kbId, KbVisibilityScope.current());
    }

    @Override
    public Boolean insert(AiKnowledgeBaseBo bo) {
        AiModel model = requireEmbeddingModel(bo.getEmbeddingModelId());
        AiKnowledgeBase entity = MapstructUtils.convert(bo, AiKnowledgeBase.class);
        entity.setDimension(model.getDimension());
        entity.setChunkSize(defaultIfNull(bo.getChunkSize(), AiRetrievalConstants.DEFAULT_CHUNK_SIZE));
        entity.setChunkOverlap(defaultIfNull(bo.getChunkOverlap(), AiRetrievalConstants.DEFAULT_CHUNK_OVERLAP));
        entity.setTopK(defaultIfNull(bo.getTopK(), AiRetrievalConstants.DEFAULT_TOP_K));
        validateChunkParams(entity.getChunkSize(), entity.getChunkOverlap());
        entity.setScopeType(KbScopeType.of(bo.getScopeType()).getCode());
        return knowledgeBaseMapper.insert(entity) > 0;
    }

    @Override
    public Boolean update(AiKnowledgeBaseBo bo) {
        if (bo.getKbId() == null) {
            throw new ServiceException("知识库ID不能为空");
        }
        AiKnowledgeBase existing = KbSupport.requireVisible(knowledgeBaseMapper, bo.getKbId());
        // 换向量模型等于换向量空间，历史分片无法与新向量比较，只能新建知识库重传文档
        if (bo.getEmbeddingModelId() != null && !bo.getEmbeddingModelId().equals(existing.getEmbeddingModelId())) {
            throw new ServiceException("向量模型创建后不可修改，如需更换请新建知识库并重新上传文档");
        }
        AiKnowledgeBase entity = MapstructUtils.convert(bo, AiKnowledgeBase.class);
        entity.setEmbeddingModelId(existing.getEmbeddingModelId());
        entity.setDimension(existing.getDimension());
        if (bo.getScopeType() != null) {
            entity.setScopeType(KbScopeType.of(bo.getScopeType()).getCode());
        }
        int chunkSize = bo.getChunkSize() != null ? bo.getChunkSize()
            : defaultIfNull(existing.getChunkSize(), AiRetrievalConstants.DEFAULT_CHUNK_SIZE);
        int chunkOverlap = bo.getChunkOverlap() != null ? bo.getChunkOverlap()
            : defaultIfNull(existing.getChunkOverlap(), AiRetrievalConstants.DEFAULT_CHUNK_OVERLAP);
        validateChunkParams(chunkSize, chunkOverlap);
        return knowledgeBaseMapper.updateById(entity) > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteByIds(Long[] kbIds) {
        List<Long> ids = Arrays.stream(kbIds).distinct().toList();
        List<AiKnowledgeBase> bases = knowledgeBaseMapper.selectVisibleKbByIds(ids, KbVisibilityScope.current());
        // 显式拒绝而不是静默跳过，避免"删了但没删干净"被误认为成功
        if (bases.size() != ids.size()) {
            throw new ServiceException("存在不存在或无访问权限的知识库，无法删除");
        }
        List<DeletedKbResources> resources = new ArrayList<>(bases.size());
        for (AiKnowledgeBase base : bases) {
            VectorSpace space = KbSupport.spaceOf(vectorProperties, base);
            List<AiDocument> documents = documentMapper.selectListByKbId(base.getKbId());
            if (!documents.isEmpty()) {
                documentMapper.deleteByIds(documents.stream().map(AiDocument::getDocId).toList());
            }
            resources.add(new DeletedKbResources(base.getKbId(), space, documents));
        }
        boolean removed = knowledgeBaseMapper.deleteByIds(ids) > 0;
        if (removed) {
            // 外部存储副作用不可回滚：数据库事务提交后再清理向量与原始文件，
            // 避免回滚后数据还在而检索与原文已经丢了
            runAfterCommit(() -> cleanupDeletedKnowledgeBases(resources));
        }
        return removed;
    }

    /**
     * 事务提交后执行清理；没有事务上下文（如单测直接调用）时立即执行
     */
    private void runAfterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /**
     * 清理已删除知识库的向量与原始文件，单项失败只记日志并保留定位信息，不影响其它资源
     */
    private void cleanupDeletedKnowledgeBases(List<DeletedKbResources> resources) {
        for (DeletedKbResources resource : resources) {
            for (AiDocument document : resource.documents()) {
                cleanupDocumentResources(resource.space(), document);
            }
            if (resource.space() != null) {
                try {
                    vectorStore.deleteByKb(resource.space(), resource.kbId());
                } catch (Exception e) {
                    log.error("知识库记录已删除但向量清理失败，需人工清理 kbId={} space={}",
                        resource.kbId(), resource.space().collection(), e);
                }
            }
        }
    }

    private void cleanupDocumentResources(VectorSpace space, AiDocument document) {
        if (space != null) {
            try {
                vectorStore.deleteByDoc(space, document.getDocId());
            } catch (Exception e) {
                log.error("知识库已删除但文档向量清理失败，需人工清理 docId={} space={}",
                    document.getDocId(), space.collection(), e);
            }
        }
        try {
            documentStorage.delete(document.getStoragePath());
        } catch (Exception e) {
            log.error("知识库已删除但文档原始文件清理失败，需人工清理 docId={} path={}",
                document.getDocId(), document.getStoragePath(), e);
        }
    }

    /**
     * 已从数据库删除、待清理外部存储的知识库资源
     */
    private record DeletedKbResources(Long kbId, VectorSpace space, List<AiDocument> documents) {
    }

    /**
     * 分片重叠长度必须小于分片长度，否则步进非正、分片无法推进
     */
    private void validateChunkParams(Integer chunkSize, Integer chunkOverlap) {
        if (chunkSize != null && chunkOverlap != null && chunkOverlap >= chunkSize) {
            throw new ServiceException("分片重叠长度必须小于分片长度");
        }
    }

    private AiModel requireEmbeddingModel(Long modelId) {
        AiModel model = modelMapper.selectById(modelId);
        if (model == null) {
            throw new ServiceException("向量模型不存在");
        }
        if (!AiModelType.EMBEDDING.is(model.getModelType())) {
            throw new ServiceException("所选模型不是向量模型，请先在模型管理中配置类型为 embedding 的模型");
        }
        if (model.getDimension() == null || model.getDimension() <= 0) {
            throw new ServiceException("向量模型缺少维度配置，请在模型管理中补充维度");
        }
        return model;
    }

    private void fillModelName(List<AiKnowledgeBaseVo> list) {
        RowFillers.fillNames(list, AiKnowledgeBaseVo::getEmbeddingModelId,
            AiKnowledgeBaseVo::setEmbeddingModelName,
            () -> modelMapper.selectModelNameMap(
                RowFillers.distinctIds(list, AiKnowledgeBaseVo::getEmbeddingModelId)));
    }

    private void fillDocCount(List<AiKnowledgeBaseVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<Long> kbIds = list.stream().map(AiKnowledgeBaseVo::getKbId).toList();
        Map<Long, Integer> countMap = documentMapper.selectDocCountMap(kbIds);
        list.forEach(vo -> vo.setDocCount(countMap.getOrDefault(vo.getKbId(), 0)));
    }

    /**
     * 回填资源授权状态，让列表能直接标出「已限定 N 个角色/用户」以及当前账号能否使用
     * <p>
     * 知识库同时受可见范围与资源授权两道闸门约束，只在授权页看配置很容易漏掉另一道，
     * 所以在列表上把授权状态显式带出来。
     */
    private void fillGrantInfo(List<AiKnowledgeBaseVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<Long> kbIds = list.stream().map(AiKnowledgeBaseVo::getKbId).toList();
        Map<Long, Integer> countMap = kbAccessService.grantCounts(kbIds);
        // 列表本身已按可见范围过滤，能否使用只差资源授权这一道闸门
        Set<Long> granted = kbAccessService.accessibleIds(kbIds);
        for (AiKnowledgeBaseVo vo : list) {
            int count = countMap.getOrDefault(vo.getKbId(), 0);
            vo.setGrantCount(count);
            vo.setGrantRestricted(count > 0);
            vo.setGranted(granted.contains(vo.getKbId()));
        }
    }

    private Integer defaultIfNull(Integer value, int defaultValue) {
        return value == null ? defaultValue : value;
    }

}
