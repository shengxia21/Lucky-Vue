package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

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
import com.lucky.ai.context.KbVisibilityScope;
import com.lucky.common.vector.model.VectorSpace;
import com.lucky.common.vector.VectorStore;
import com.lucky.common.vector.config.VectorProperties;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
        Set<Long> accessible = kbAccessService.accessibleIds(list.stream().map(AiKnowledgeBaseVo::getKbId).toList());
        if (accessible.size() == list.size()) {
            return list;
        }
        return list.stream().filter(vo -> accessible.contains(vo.getKbId())).toList();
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
        entity.setChunkSize(defaultIfNull(bo.getChunkSize(), 500));
        entity.setChunkOverlap(defaultIfNull(bo.getChunkOverlap(), 80));
        entity.setTopK(defaultIfNull(bo.getTopK(), 5));
        entity.setScopeType(KbScopeType.of(bo.getScopeType()).getCode());
        return knowledgeBaseMapper.insert(entity) > 0;
    }

    @Override
    public Boolean update(AiKnowledgeBaseBo bo) {
        if (bo.getKbId() == null) {
            throw new ServiceException("知识库ID不能为空");
        }
        AiKnowledgeBase existing = requireVisible(bo.getKbId());
        // 换向量模型等于换向量空间，历史分片无法与新向量比较，只能新建知识库重传文档
        if (bo.getEmbeddingModelId() != null && !bo.getEmbeddingModelId().equals(existing.getEmbeddingModelId())) {
            throw new ServiceException("向量模型创建后不可修改，如需更换请新建知识库并重新上传文档");
        }
        AiKnowledgeBase entity = MapstructUtils.convert(bo, AiKnowledgeBase.class);
        entity.setEmbeddingModelId(existing.getEmbeddingModelId());
        entity.setDimension(existing.getDimension());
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
        for (AiKnowledgeBase base : bases) {
            VectorSpace space = spaceOf(base);
            List<AiDocument> documents = documentMapper.selectListByKbId(base.getKbId());
            for (AiDocument document : documents) {
                if (space != null) {
                    vectorStore.deleteByDoc(space, document.getDocId());
                }
                documentStorage.delete(document.getStoragePath());
            }
            if (!documents.isEmpty()) {
                documentMapper.deleteByIds(documents.stream().map(AiDocument::getDocId).toList());
            }
            if (space != null) {
                vectorStore.deleteByKb(space, base.getKbId());
            }
        }
        return knowledgeBaseMapper.deleteByIds(ids) > 0;
    }

    /**
     * 读取当前用户可见的知识库，不可见等同于不存在，避免暴露资源是否存在
     */
    private AiKnowledgeBase requireVisible(Long kbId) {
        if (kbId == null) {
            throw new ServiceException("知识库ID不能为空");
        }
        AiKnowledgeBase base = knowledgeBaseMapper.selectVisibleKbById(kbId, KbVisibilityScope.current());
        if (base == null) {
            throw new ServiceException("知识库不存在或无访问权限：" + kbId);
        }
        return base;
    }

    /**
     * 定位知识库所属的向量空间；维度缺失时返回 null，调用方跳过向量清理而不阻断删除
     */
    private VectorSpace spaceOf(AiKnowledgeBase base) {
        try {
            return VectorSpace.of(vectorProperties.getTable(), base.getEmbeddingModelId(), base.getDimension());
        } catch (IllegalArgumentException e) {
            log.warn("知识库缺少向量模型或维度配置，跳过向量清理：kbId={}", base.getKbId());
            return null;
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
        if (list == null || list.isEmpty()) {
            return;
        }
        Map<Long, String> nameMap = modelMapper.selectModelNameMap();
        list.forEach(vo -> vo.setEmbeddingModelName(nameMap.get(vo.getEmbeddingModelId())));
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
