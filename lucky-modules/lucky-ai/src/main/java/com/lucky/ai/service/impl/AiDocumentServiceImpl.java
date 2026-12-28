package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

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
import com.lucky.ai.context.AiUserContext;
import com.lucky.ai.context.KbVisibilityScope;
import com.lucky.common.rag.parse.DocumentParser;
import com.lucky.common.vector.model.VectorSpace;
import com.lucky.common.vector.VectorStore;
import com.lucky.common.vector.config.VectorProperties;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

/**
 * AI 知识库文档服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiDocumentServiceImpl implements IAiDocumentService {

    /**
     * 通用二进制流类型：部分客户端无法识别扩展名时统一按字节流上传，最终以扩展名白名单为准
     */
    private static final Set<String> GENERIC_CONTENT_TYPES = Set.of("", "application/octet-stream");

    /**
     * 扩展名与允许的 MIME 类型白名单，与解析器支持的类型保持一致
     */
    private static final Map<String, Set<String>> ALLOWED_CONTENT_TYPES = Map.of(
        "pdf", allowedContentTypes(Set.of("application/pdf", "application/x-pdf")),
        "docx", allowedContentTypes(Set.of(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/zip")),
        "txt", allowedContentTypes(Set.of("text/plain", "text/x-log")),
        "md", allowedContentTypes(Set.of("text/plain", "text/markdown", "text/x-markdown")),
        "markdown", allowedContentTypes(Set.of("text/plain", "text/markdown", "text/x-markdown")),
        "csv", allowedContentTypes(Set.of("text/csv", "text/plain", "application/vnd.ms-excel")),
        "log", allowedContentTypes(Set.of("text/plain", "text/x-log"))
    );

    /**
     * 单文件大小上限，与 {@code spring.servlet.multipart.max-file-size} 保持一致
     */
    private static final long MAX_FILE_SIZE_BYTES = 10L * 1024 * 1024;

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
        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new ServiceException("文件大小不能超过 " + (MAX_FILE_SIZE_BYTES / 1024 / 1024)
                + "MB，请压缩后重新上传");
        }
        String ext = extension(fileName);
        validateFileType(ext, file.getContentType());

        AiDocument document = new AiDocument();
        document.setKbId(knowledgeBase.getKbId());
        document.setDocName(fileName);
        document.setFileType(ext);
        document.setFileSize(file.getSize());
        document.setParseStatus(DocParseStatus.PENDING.getCode());
        document.setChunkCount(0);
        document.setCharCount(0);
        documentMapper.insert(document);

        try {
            String path = documentStorage.save(document.getDocId(), fileName, file.getBytes());
            document.setStoragePath(path);
            documentMapper.updateById(document);
        } catch (Exception e) {
            // 文件落盘或回写路径失败时补偿删除刚插入的文档行，
            // 避免残留永远「待解析」、又没有存储路径可重试的孤儿记录
            deleteUploadedRow(document.getDocId());
            if (e instanceof ServiceException serviceException) {
                throw serviceException;
            }
            throw new ServiceException("文件读取失败：" + e.getMessage());
        }

        submitIndex(document.getDocId());
        return true;
    }

    /**
     * 上传失败后清理已插入的文档行；清理失败只记日志，保留原始异常向上抛出
     */
    private void deleteUploadedRow(Long docId) {
        try {
            documentMapper.deleteById(docId);
        } catch (Exception e) {
            log.error("上传失败后清理文档记录失败 docId={}", docId, e);
        }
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
    public Boolean deleteById(Long docId) {
        AiDocument document = documentMapper.selectById(docId);
        if (document == null) {
            return false;
        }
        AiKnowledgeBase base = requireVisible(document.getKbId());
        VectorSpace space = spaceOf(base);
        // 先删除数据库记录再清理向量与原始文件：外部存储不可回滚，
        // 若先清理而删库失败或回滚，记录还在但检索与原文已经丢了
        boolean removed = documentMapper.deleteById(docId) > 0;
        if (!removed) {
            return false;
        }
        cleanupDocResources(space, docId, document.getStoragePath());
        return true;
    }

    @Override
    public Boolean deleteByIds(Long[] docIds) {
        List<Long> ids = Arrays.stream(docIds).distinct().toList();
        // 整批先校验再删除：任一篇不存在都显式拒绝，避免部分删除后返回失败让人误以为整批未删
        List<AiDocument> documents = new ArrayList<>(ids.size());
        List<VectorSpace> spaces = new ArrayList<>(ids.size());
        for (Long docId : ids) {
            AiDocument document = documentMapper.selectById(docId);
            if (document == null) {
                throw new ServiceException("存在不存在的文档，无法删除：" + docId);
            }
            AiKnowledgeBase base = requireVisible(document.getKbId());
            documents.add(document);
            spaces.add(spaceOf(base));
        }
        boolean all = true;
        for (int i = 0; i < documents.size(); i++) {
            AiDocument document = documents.get(i);
            boolean removed = documentMapper.deleteById(document.getDocId()) > 0;
            all = all && removed;
            if (removed) {
                cleanupDocResources(spaces.get(i), document.getDocId(), document.getStoragePath());
            }
        }
        return all;
    }

    /**
     * 清理文档对应的向量与原始文件
     * <p>
     * 数据库记录已经删除后才执行；清理失败只记录带定位信息的错误日志，不回滚也不阻断删除，
     * 避免残留向量继续被检索命中，同时保留人工清理所需线索。
     */
    private void cleanupDocResources(VectorSpace space, Long docId, String storagePath) {
        if (space != null) {
            try {
                vectorStore.deleteByDoc(space, docId);
            } catch (Exception e) {
                log.error("文档记录已删除但向量清理失败，需人工清理 docId={} space={}", docId,
                    space.collection(), e);
            }
        }
        try {
            documentStorage.delete(storagePath);
        } catch (Exception e) {
            log.error("文档记录已删除但原始文件清理失败，需人工清理 docId={} path={}", docId, storagePath, e);
        }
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

    /**
     * 上传阶段同步校验扩展名与 MIME 类型白名单，不支持的类型立即拒绝，不等异步解析再报错
     */
    private void validateFileType(String extension, String contentType) {
        if (!DocumentParser.supportedExtensions().contains(extension)) {
            String displayed = extension.isEmpty() ? "无扩展名" : "." + extension;
            throw new ServiceException("不支持的文件类型：" + displayed
                + "，仅支持 " + String.join("、", DocumentParser.supportedExtensions().stream().sorted().toList()));
        }
        Set<String> allowed = ALLOWED_CONTENT_TYPES.getOrDefault(extension, Set.of());
        if (!allowed.contains(normalizeContentType(contentType))) {
            throw new ServiceException("文件 MIME 类型不在支持范围内：" + contentType + "（." + extension + "）");
        }
    }

    private String normalizeContentType(String contentType) {
        if (contentType == null) {
            return "";
        }
        String normalized = contentType.trim().toLowerCase(Locale.ROOT);
        int semicolon = normalized.indexOf(';');
        return semicolon >= 0 ? normalized.substring(0, semicolon).trim() : normalized;
    }

    private static Set<String> allowedContentTypes(Set<String> specific) {
        Set<String> all = new HashSet<>(specific);
        all.addAll(GENERIC_CONTENT_TYPES);
        return Set.copyOf(all);
    }

    private String extension(String fileName) {
        int index = fileName.lastIndexOf('.');
        return index < 0 ? "" : fileName.substring(index + 1).toLowerCase(Locale.ROOT);
    }

}
