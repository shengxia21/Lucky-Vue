package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiDocument;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.domain.AiModel;
import com.lucky.ai.domain.bo.AiDocumentBo;
import com.lucky.ai.domain.bo.AiKnowledgeBaseBo;
import com.lucky.ai.domain.vo.AiDocumentVo;
import com.lucky.ai.domain.vo.AiKnowledgeBaseVo;
import com.lucky.ai.enums.DocParseStatus;
import com.lucky.ai.enums.KbScopeType;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.rag.index.DocumentIndexService;
import com.lucky.ai.rag.retrieve.HybridRetriever;
import com.lucky.ai.rag.retrieve.RetrievedChunk;
import com.lucky.ai.rag.storage.DocumentStorage;
import com.lucky.ai.vector.VectorSpace;
import com.lucky.ai.vector.VectorStore;
import com.lucky.ai.vector.config.VectorProperties;
import com.lucky.ai.service.IAiKnowledgeService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * AI 知识库服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class AiKnowledgeServiceImpl implements IAiKnowledgeService {

    private final AiKnowledgeBaseMapper knowledgeBaseMapper;
    private final AiDocumentMapper documentMapper;
    private final AiModelMapper modelMapper;
    private final DocumentStorage documentStorage;
    private final DocumentIndexService documentIndexService;
    private final HybridRetriever hybridRetriever;
    private final VectorStore vectorStore;
    private final VectorProperties vectorProperties;

    @Override
    public PageResult<AiKnowledgeBaseVo> queryPage(AiKnowledgeBaseBo bo, PageQuery pageQuery) {
        LambdaQueryWrapper<AiKnowledgeBase> lqw = new LambdaQueryWrapper<AiKnowledgeBase>()
            .like(StringUtils.isNotBlank(bo.getKbName()), AiKnowledgeBase::getKbName, bo.getKbName())
            .eq(StringUtils.isNotBlank(bo.getStatus()), AiKnowledgeBase::getStatus, bo.getStatus())
            .orderByDesc(AiKnowledgeBase::getCreateTime);
        Page<AiKnowledgeBaseVo> page = knowledgeBaseMapper.selectVoPage(pageQuery.build(), lqw);
        fillModelName(page.getRecords());
        fillDocCount(page.getRecords());
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiKnowledgeBaseVo> queryList() {
        List<AiKnowledgeBaseVo> list = knowledgeBaseMapper.selectVoList(new LambdaQueryWrapper<AiKnowledgeBase>()
            .eq(AiKnowledgeBase::getStatus, "0")
            .orderByDesc(AiKnowledgeBase::getCreateTime));
        fillModelName(list);
        return list;
    }

    @Override
    public AiKnowledgeBaseVo queryById(Long kbId) {
        return knowledgeBaseMapper.selectVoById(kbId);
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
        AiKnowledgeBase existing = knowledgeBaseMapper.selectById(bo.getKbId());
        if (existing == null) {
            throw new ServiceException("知识库不存在");
        }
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
        List<AiKnowledgeBase> bases = knowledgeBaseMapper.selectByIds(Arrays.asList(kbIds));
        for (AiKnowledgeBase base : bases) {
            VectorSpace space = spaceOf(base);
            List<AiDocument> documents = documentMapper.selectList(new LambdaQueryWrapper<AiDocument>()
                .eq(AiDocument::getKbId, base.getKbId()));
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
        return knowledgeBaseMapper.deleteByIds(Arrays.asList(kbIds)) > 0;
    }

    @Override
    public PageResult<AiDocumentVo> queryDocPage(AiDocumentBo bo, PageQuery pageQuery) {
        LambdaQueryWrapper<AiDocument> lqw = new LambdaQueryWrapper<AiDocument>()
            .eq(bo.getKbId() != null, AiDocument::getKbId, bo.getKbId())
            .like(StringUtils.isNotBlank(bo.getDocName()), AiDocument::getDocName, bo.getDocName())
            .eq(StringUtils.isNotBlank(bo.getParseStatus()), AiDocument::getParseStatus, bo.getParseStatus())
            .orderByDesc(AiDocument::getCreateTime);
        Page<AiDocumentVo> page = documentMapper.selectVoPage(pageQuery.build(), lqw);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public Boolean upload(Long kbId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ServiceException("上传文件不能为空");
        }
        AiKnowledgeBase knowledgeBase = knowledgeBaseMapper.selectById(kbId);
        if (knowledgeBase == null) {
            throw new ServiceException("知识库不存在");
        }
        String fileName = file.getOriginalFilename();
        if (fileName == null || fileName.isBlank()) {
            throw new ServiceException("文件名不能为空");
        }

        AiDocument document = new AiDocument();
        document.setKbId(kbId);
        document.setDocName(fileName);
        document.setFileType(extension(fileName));
        document.setFileSize(file.getSize());
        document.setParseStatus(DocParseStatus.PENDING.getCode());
        document.setChunkCount(0);
        document.setCharCount(0);
        documentMapper.insert(document);

        try {
            String path = documentStorage.save(document.getDocId(), fileName, file.getBytes());
            document.setStoragePath(path);
            documentMapper.updateById(document);
        } catch (IOException e) {
            throw new ServiceException("文件读取失败：" + e.getMessage());
        }

        documentIndexService.indexAsync(document.getDocId());
        return true;
    }

    @Override
    public Boolean reindex(Long docId) {
        AiDocument document = documentMapper.selectById(docId);
        if (document == null) {
            throw new ServiceException("文档不存在");
        }
        documentIndexService.indexAsync(docId);
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteDoc(Long docId) {
        AiDocument document = documentMapper.selectById(docId);
        if (document == null) {
            return false;
        }
        AiKnowledgeBase base = knowledgeBaseMapper.selectById(document.getKbId());
        VectorSpace space = base == null ? null : spaceOf(base);
        if (space != null) {
            vectorStore.deleteByDoc(space, docId);
        }
        documentStorage.delete(document.getStoragePath());
        return documentMapper.deleteById(docId) > 0;
    }

    @Override
    public List<RetrievedChunk> search(Long kbId, String query, Integer topK) {
        if (StringUtils.isBlank(query)) {
            throw new ServiceException("检索内容不能为空");
        }
        return hybridRetriever.retrieve(query, topK == null || topK <= 0 ? 5 : Math.min(topK, 20), kbId);
    }

    // ------------------------------------------------------------------ 私有方法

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
        if (!"embedding".equals(model.getModelType())) {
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
        Map<Long, String> nameMap = modelMapper.selectList(null).stream()
            .collect(java.util.stream.Collectors.toMap(AiModel::getModelId, AiModel::getModelName, (a, b) -> a));
        list.forEach(vo -> vo.setEmbeddingModelName(nameMap.get(vo.getEmbeddingModelId())));
    }

    private void fillDocCount(List<AiKnowledgeBaseVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<Long> kbIds = list.stream().map(AiKnowledgeBaseVo::getKbId).toList();
        List<Map<String, Object>> rows = documentMapper.selectMaps(new QueryWrapper<AiDocument>()
            .select("kb_id", "count(*) as doc_count")
            .in("kb_id", kbIds)
            .groupBy("kb_id"));
        Map<Long, Integer> countMap = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Object kbId = row.get("kb_id");
            Object count = row.get("doc_count");
            if (kbId != null && count != null) {
                countMap.put(((Number) kbId).longValue(), ((Number) count).intValue());
            }
        }
        list.forEach(vo -> vo.setDocCount(countMap.getOrDefault(vo.getKbId(), 0)));
    }

    private Integer defaultIfNull(Integer value, int defaultValue) {
        return value == null ? defaultValue : value;
    }

    private String extension(String fileName) {
        int index = fileName.lastIndexOf('.');
        return index < 0 ? "" : fileName.substring(index + 1).toLowerCase(Locale.ROOT);
    }

}
