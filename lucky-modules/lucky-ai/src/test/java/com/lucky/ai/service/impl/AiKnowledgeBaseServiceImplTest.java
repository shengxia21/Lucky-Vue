package com.lucky.ai.service.impl;

import com.lucky.ai.domain.AiDocument;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.knowledge.KbAccessService;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.common.rag.storage.DocumentStorage;
import com.lucky.common.vector.spi.VectorStore;
import com.lucky.common.vector.config.VectorProperties;
import com.lucky.common.vector.model.VectorSpace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.when;

/**
 * 知识库删除的外部副作用次序
 * <p>
 * 向量与原始文件不存在回滚：必须先把数据库记录删干净，再清理外部存储，
 * 否则一旦数据库删除失败或回滚，记录还在但检索与原文已经丢了。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiKnowledgeBaseServiceImplTest {

    @Mock
    private AiKnowledgeBaseMapper knowledgeBaseMapper;
    @Mock
    private AiDocumentMapper documentMapper;
    @Mock
    private AiModelMapper modelMapper;
    @Mock
    private DocumentStorage documentStorage;
    @Mock
    private VectorStore vectorStore;
    @Mock
    private VectorProperties vectorProperties;
    @Mock
    private KbAccessService kbAccessService;

    @InjectMocks
    private AiKnowledgeBaseServiceImpl knowledgeBaseService;

    @Test
    @DisplayName("删除知识库：先删文档与知识库记录，再清理向量与原始文件")
    void deleteByIdsRemovesDatabaseBeforeExternalCleanup() {
        AiKnowledgeBase base = base();
        AiDocument document = new AiDocument();
        document.setDocId(7L);
        document.setStoragePath("ai-docs/7.md");
        when(knowledgeBaseMapper.selectVisibleKbByIds(eq(List.of(1L)), any())).thenReturn(List.of(base));
        when(documentMapper.selectListByKbId(1L)).thenReturn(List.of(document));
        when(vectorProperties.getTable()).thenReturn("ai_chunk");
        when(knowledgeBaseMapper.deleteByIds(List.of(1L))).thenReturn(1);

        assertThat(knowledgeBaseService.deleteByIds(new Long[]{1L})).isTrue();

        InOrder order = inOrder(documentMapper, knowledgeBaseMapper, vectorStore, documentStorage);
        order.verify(documentMapper).deleteByIds(List.of(7L));
        order.verify(knowledgeBaseMapper).deleteByIds(List.of(1L));
        order.verify(vectorStore).deleteByDoc(any(VectorSpace.class), eq(7L));
        order.verify(documentStorage).delete("ai-docs/7.md");
        order.verify(vectorStore).deleteByKb(any(VectorSpace.class), eq(1L));
    }

    @Test
    @DisplayName("删除知识库：向量清理失败不影响删除结果")
    void deleteByIdsToleratesCleanupFailure() {
        AiKnowledgeBase base = base();
        when(knowledgeBaseMapper.selectVisibleKbByIds(eq(List.of(1L)), any())).thenReturn(List.of(base));
        when(documentMapper.selectListByKbId(1L)).thenReturn(List.of());
        when(vectorProperties.getTable()).thenReturn("ai_chunk");
        when(knowledgeBaseMapper.deleteByIds(List.of(1L))).thenReturn(1);
        when(vectorStore.deleteByKb(any(VectorSpace.class), eq(1L))).thenThrow(new RuntimeException("pg down"));

        assertThat(knowledgeBaseService.deleteByIds(new Long[]{1L})).isTrue();
    }

    private AiKnowledgeBase base() {
        AiKnowledgeBase base = new AiKnowledgeBase();
        base.setKbId(1L);
        base.setEmbeddingModelId(5L);
        base.setDimension(3);
        return base;
    }

}
