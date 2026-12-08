package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.hutool.core.util.IdUtil;
import com.lucky.ai.api.AiScenes;
import com.lucky.ai.domain.AiDocument;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.domain.bo.AiDocumentBo;
import com.lucky.ai.domain.vo.AiDocumentVo;
import com.lucky.ai.enums.DocParseStatus;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.rag.index.DocumentIndexService;
import com.lucky.common.rag.storage.DocumentStorage;
import com.lucky.ai.service.IAiDocumentService;
import com.lucky.ai.support.AiUserContext;
import com.lucky.ai.support.KbVisibilityScope;
import com.lucky.common.vector.VectorSpace;
import com.lucky.common.vector.VectorStore;
import com.lucky.common.vector.config.VectorProperties;
import com.lucky.common.ai.model.AiCallContext;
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
import java.util.concurrent.RejectedExecutionException;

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

        submitIndex(document.getDocId());
        return true;
    }

    @Override
    public Boolean reindex(Long docId) {
        AiDocument document = documentMapper.selectById(docId);
        if (document == null) {
            throw new ServiceException("文档不存在");
        }
        requireVisible(document.getKbId());
        submitIndex(docId);
        return true;
    }

    /**
     * 提交异步索引
     * <p>
     * 索引跑在独立的后台池上（1 核 + 50 队列），队列满说明解析任务已积压。
     * 这时不能留一条永远「待解析」的记录：把文档标成失败并给出可重试的提示，
     * 用户在列表里能看到原因，点「重新解析」即可重来。
     *
     * @param docId 文档ID
     */
    private void submitIndex(Long docId) {
        try {
            documentIndexService.indexAsync(docId, indexContext());
        } catch (RejectedExecutionException e) {
            log.warn("索引队列已满，文档暂不解析 docId={}", docId);
            // 只更新状态字段，避免把整行覆盖成空值（updateById 默认跳过 null）
            AiDocument patch = new AiDocument();
            patch.setDocId(docId);
            patch.setParseStatus(DocParseStatus.FAILED.getCode());
            patch.setErrorMsg("索引队列繁忙，请稍后重新解析");
            documentMapper.updateById(patch);
            throw new ServiceException("索引队列繁忙，请稍后重试");
        }
    }

    /**
     * 构造索引任务的调用上下文
     * <p>
     * 上传与重新解析都在请求线程发起，此时登录态还可读；真正的解析跑在后台池上，
     * 那里读不到用户，向量化的调用日志会退化成匿名记录（user_id、dept_id 为空），
     * 按用户统计用量时就会对不上。因此在这里抓一份用户快照，随任务带进异步线程。
     */
    private AiCallContext indexContext() {
        AiUserContext user = AiUserContext.capture();
        return AiCallContext.of(IdUtil.fastSimpleUUID(), AiScenes.RAG, user.userId(), user.deptId());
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

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteByIds(Long[] docIds) {
        boolean all = true;
        for (Long docId : docIds) {
            all = deleteById(docId) && all;
        }
        return all;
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
