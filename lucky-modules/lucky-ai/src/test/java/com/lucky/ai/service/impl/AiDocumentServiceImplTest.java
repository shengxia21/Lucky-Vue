package com.lucky.ai.service.impl;

import com.lucky.ai.domain.AiDocument;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.enums.DocParseStatus;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.rag.index.DocumentIndexService;
import com.lucky.common.rag.storage.DocumentStorage;
import com.lucky.common.vector.spi.VectorStore;
import com.lucky.common.vector.config.VectorProperties;
import com.lucky.common.vector.model.VectorSpace;
import com.lucky.common.core.exception.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.RejectedExecutionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 文档索引提交
 * <p>
 * 索引跑在独立后台池上，队列满时提交会被拒绝。这种场景最容易出问题的地方不是报错，
 * 而是「文档永远停在待解析」——用户以为在处理，实际根本没排上队。这里锁住失败标记。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AiDocumentServiceImplTest {

    private static final Long DOC_ID = 7L;
    private static final Long KB_ID = 1L;

    @Mock
    private AiDocumentMapper documentMapper;
    @Mock
    private AiKnowledgeBaseMapper knowledgeBaseMapper;
    @Mock
    private DocumentStorage documentStorage;
    @Mock
    private DocumentIndexService documentIndexService;
    @Mock
    private VectorStore vectorStore;
    @Mock
    private VectorProperties vectorProperties;

    @InjectMocks
    private AiDocumentServiceImpl documentService;

    @Test
    @DisplayName("索引队列满：文档标为失败并提示重试，不留「待解析」假象")
    void marksFailedWhenIndexQueueRejects() {
        when(documentMapper.selectById(DOC_ID)).thenReturn(document());
        when(knowledgeBaseMapper.selectVisibleKbById(eq(KB_ID), any())).thenReturn(new AiKnowledgeBase());
        doThrow(new RejectedExecutionException("队列已满")).when(documentIndexService).indexAsync(eq(DOC_ID), any());

        assertThatThrownBy(() -> documentService.reindex(DOC_ID))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("繁忙");

        ArgumentCaptor<AiDocument> captor = ArgumentCaptor.forClass(AiDocument.class);
        verify(documentMapper).updateById(captor.capture());
        assertThat(captor.getValue().getDocId()).isEqualTo(DOC_ID);
        assertThat(captor.getValue().getParseStatus()).isEqualTo(DocParseStatus.FAILED.getCode());
        assertThat(captor.getValue().getErrorMsg()).contains("索引队列繁忙");
    }

    @Test
    @DisplayName("正常提交：不改状态，由索引线程自己推进")
    void submitsWithoutTouchingStatus() {
        when(documentMapper.selectById(DOC_ID)).thenReturn(document());
        when(knowledgeBaseMapper.selectVisibleKbById(eq(KB_ID), any())).thenReturn(new AiKnowledgeBase());

        assertThat(documentService.reindex(DOC_ID)).isTrue();

        verify(documentIndexService).indexAsync(eq(DOC_ID), any());
        verify(documentMapper, org.mockito.Mockito.never()).updateById(any(AiDocument.class));
    }

    @Test
    @DisplayName("上传不支持的文件类型：同步拒绝，不落库也不保存文件")
    void uploadRejectsUnsupportedExtension() {
        when(knowledgeBaseMapper.selectVisibleKbById(eq(KB_ID), any())).thenReturn(visibleBase());
        MultipartFile file = new MockMultipartFile("file", "tool.exe", "application/octet-stream", new byte[]{1, 2});

        assertThatThrownBy(() -> documentService.upload(KB_ID, file))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("不支持的文件类型")
            .hasMessageContaining(".exe");

        verify(documentMapper, org.mockito.Mockito.never()).insert(any(AiDocument.class));
        verify(documentStorage, org.mockito.Mockito.never()).save(org.mockito.ArgumentMatchers.anyLong(), any(), any());
        verify(documentIndexService, org.mockito.Mockito.never()).indexAsync(any(), any());
    }

    @Test
    @DisplayName("上传旧版 .doc：上传阶段即拒绝，不等异步解析报错")
    void uploadRejectsLegacyDocFormat() {
        when(knowledgeBaseMapper.selectVisibleKbById(eq(KB_ID), any())).thenReturn(visibleBase());
        MultipartFile file = new MockMultipartFile("file", "旧制度.doc", "application/msword", new byte[]{1});

        assertThatThrownBy(() -> documentService.upload(KB_ID, file))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("不支持的文件类型");

        verify(documentMapper, org.mockito.Mockito.never()).insert(any(AiDocument.class));
    }

    @Test
    @DisplayName("上传扩展名与 MIME 类型不匹配：同步拒绝")
    void uploadRejectsMismatchedMimeType() {
        when(knowledgeBaseMapper.selectVisibleKbById(eq(KB_ID), any())).thenReturn(visibleBase());
        MultipartFile file = new MockMultipartFile("file", "说明.txt", "image/png", new byte[]{1});

        assertThatThrownBy(() -> documentService.upload(KB_ID, file))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("MIME 类型");

        verify(documentMapper, org.mockito.Mockito.never()).insert(any(AiDocument.class));
        verify(documentStorage, org.mockito.Mockito.never()).save(org.mockito.ArgumentMatchers.anyLong(), any(), any());
    }

    @Test
    @DisplayName("上传超限文件：超过单文件上限时同步拒绝，不落库也不保存文件")
    void uploadRejectsOversizedFile() {
        when(knowledgeBaseMapper.selectVisibleKbById(eq(KB_ID), any())).thenReturn(visibleBase());
        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getOriginalFilename()).thenReturn("big.txt");
        when(file.getSize()).thenReturn(10L * 1024 * 1024 + 1);

        assertThatThrownBy(() -> documentService.upload(KB_ID, file))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("文件大小不能超过");

        verify(documentMapper, org.mockito.Mockito.never()).insert(any(AiDocument.class));
        verify(documentStorage, org.mockito.Mockito.never()).save(org.mockito.ArgumentMatchers.anyLong(), any(), any());
    }

    @Test
    @DisplayName("上传保存文件失败：补偿删除已插入的文档行，不留待解析孤儿记录")
    void uploadCleansUpRowWhenFileSaveFails() {
        when(knowledgeBaseMapper.selectVisibleKbById(eq(KB_ID), any())).thenReturn(visibleBase());
        when(documentMapper.insert(any(AiDocument.class))).thenAnswer(invocation -> {
            AiDocument document = invocation.getArgument(0);
            document.setDocId(DOC_ID);
            return 1;
        });
        byte[] content = "退款需在七日内申请".getBytes(StandardCharsets.UTF_8);
        when(documentStorage.save(eq(DOC_ID), eq("售后政策.md"), eq(content)))
            .thenThrow(new ServiceException("文档保存失败：磁盘已满"));
        MultipartFile file = new MockMultipartFile("file", "售后政策.md", "text/markdown", content);

        assertThatThrownBy(() -> documentService.upload(KB_ID, file))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("文档保存失败");

        verify(documentMapper).deleteById(DOC_ID);
        verify(documentIndexService, org.mockito.Mockito.never()).indexAsync(any(), any());
    }

    @Test
    @DisplayName("上传支持的文件：携带字符集参数的 MIME 也能通过，保存文件并提交索引")
    void uploadAcceptsSupportedFile() {
        when(knowledgeBaseMapper.selectVisibleKbById(eq(KB_ID), any())).thenReturn(visibleBase());
        when(documentMapper.insert(any(AiDocument.class))).thenAnswer(invocation -> {
            AiDocument document = invocation.getArgument(0);
            document.setDocId(DOC_ID);
            return 1;
        });
        byte[] content = "退款需在七日内申请".getBytes(StandardCharsets.UTF_8);
        when(documentStorage.save(eq(DOC_ID), eq("售后政策.md"), eq(content))).thenReturn("ai-docs/7.md");
        when(documentMapper.updateById(any(AiDocument.class))).thenReturn(1);
        MultipartFile file = new MockMultipartFile("file", "售后政策.md", "text/markdown; charset=UTF-8", content);

        assertThat(documentService.upload(KB_ID, file)).isTrue();

        ArgumentCaptor<AiDocument> inserted = ArgumentCaptor.forClass(AiDocument.class);
        verify(documentMapper).insert(inserted.capture());
        assertThat(inserted.getValue().getFileType()).isEqualTo("md");
        assertThat(inserted.getValue().getParseStatus()).isEqualTo(DocParseStatus.PENDING.getCode());
        verify(documentStorage).save(DOC_ID, "售后政策.md", content);
        verify(documentIndexService).indexAsync(eq(DOC_ID), any());
    }

    @Test
    @DisplayName("批量删除文档：任一文档不存在时整批显式拒绝，不删库也不清理向量与文件")
    void deleteByIdsRejectsWhenAnyDocumentMissing() {
        AiDocument existing = document();
        existing.setStoragePath("ai-docs/7.md");
        when(documentMapper.selectById(DOC_ID)).thenReturn(existing);
        when(knowledgeBaseMapper.selectVisibleKbById(eq(KB_ID), any())).thenReturn(visibleBase());
        when(documentMapper.selectById(8L)).thenReturn(null);

        assertThatThrownBy(() -> documentService.deleteByIds(new Long[]{DOC_ID, 8L}))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("不存在的文档");

        verify(documentMapper, org.mockito.Mockito.never()).deleteById(anyLong());
        verifyNoInteractions(vectorStore, documentStorage);
    }

    @Test
    @DisplayName("删除文档：先删数据库记录再清理外部存储，向量清理失败仍清理文件并返回成功")
    void deleteByIdCleansExternalAfterDatabaseDelete() {
        AiDocument document = document();
        document.setStoragePath("ai-docs/7.md");
        AiKnowledgeBase base = visibleBase();
        base.setEmbeddingModelId(5L);
        base.setDimension(3);
        when(documentMapper.selectById(DOC_ID)).thenReturn(document);
        when(knowledgeBaseMapper.selectVisibleKbById(eq(KB_ID), any())).thenReturn(base);
        when(vectorProperties.getTable()).thenReturn("ai_chunk");
        when(documentMapper.deleteById(DOC_ID)).thenReturn(1);
        when(vectorStore.deleteByDoc(any(VectorSpace.class), eq(DOC_ID)))
            .thenThrow(new RuntimeException("向量库不可用"));

        assertThat(documentService.deleteById(DOC_ID)).isTrue();

        InOrder order = inOrder(documentMapper, vectorStore, documentStorage);
        order.verify(documentMapper).deleteById(DOC_ID);
        order.verify(vectorStore).deleteByDoc(any(VectorSpace.class), eq(DOC_ID));
        order.verify(documentStorage).delete("ai-docs/7.md");
    }

    private AiKnowledgeBase visibleBase() {
        AiKnowledgeBase base = new AiKnowledgeBase();
        base.setKbId(KB_ID);
        return base;
    }

    private AiDocument document() {
        AiDocument document = new AiDocument();
        document.setDocId(DOC_ID);
        document.setKbId(KB_ID);
        document.setDocName("员工手册.pdf");
        return document;
    }

}
