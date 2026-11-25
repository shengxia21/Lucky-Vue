package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiDocument;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.domain.bo.AiDocumentBo;
import com.lucky.ai.domain.vo.AiDocumentVo;
import com.lucky.ai.enums.DocParseStatus;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.rag.index.DocumentIndexService;
import com.lucky.ai.rag.storage.DocumentStorage;
import com.lucky.ai.service.IAiDocumentService;
import com.lucky.ai.support.KbVisibilityScope;
import com.lucky.ai.vector.VectorSpace;
import com.lucky.ai.vector.VectorStore;
import com.lucky.ai.vector.config.VectorProperties;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

/**
 * AI 知识库文档服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class AiDocumentServiceImpl implements IAiDocumentService {

    private final AiDocumentMapper documentMapper;
    private final AiKnowledgeBaseMapper knowledgeBaseMapper;
    private final DocumentStorage documentStorage;
    private final DocumentIndexService documentIndexService;
    private final VectorStore vectorStore;
    private final VectorProperties vectorProperties;

    @Override
    public PageResult<AiDocumentVo> queryPage(AiDocumentBo bo, PageQuery pageQuery) {
        // 文档按知识库维度管理，未指定知识库时不返回任何数据，避免绕过可见范围
        if (bo.getKbId() == null) {
            throw new ServiceException("请先选择知识库");
        }
        requireVisible(bo.getKbId());
        Page<AiDocumentVo> page = documentMapper.selectPageDocList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiDocumentVo> queryOptionList(Long kbId) {
        requireVisible(kbId);
        return documentMapper.selectDocOptionList(kbId);
    }

    @Override
    public Boolean upload(Long kbId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ServiceException("上传文件不能为空");
        }
        AiKnowledgeBase knowledgeBase = requireVisible(kbId);
        String fileName = file.getOriginalFilename();
        if (fileName == null || fileName.isBlank()) {
            throw new ServiceException("文件名不能为空");
        }

        AiDocument document = new AiDocument();
        document.setKbId(knowledgeBase.getKbId());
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
        requireVisible(document.getKbId());
        documentIndexService.indexAsync(docId);
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteById(Long docId) {
        AiDocument document = documentMapper.selectById(docId);
        if (document == null) {
            return false;
        }
        AiKnowledgeBase base = requireVisible(document.getKbId());
        VectorSpace space = spaceOf(base);
        if (space != null) {
            vectorStore.deleteByDoc(space, docId);
        }
        documentStorage.delete(document.getStoragePath());
        return documentMapper.deleteById(docId) > 0;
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

    private String extension(String fileName) {
        int index = fileName.lastIndexOf('.');
        return index < 0 ? "" : fileName.substring(index + 1).toLowerCase(Locale.ROOT);
    }

}
