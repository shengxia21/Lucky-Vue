package com.lucky.ai.rag.index;

import com.lucky.ai.domain.AiDocument;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.enums.DocParseStatus;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.rag.EmbeddingService;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.rag.parse.DocumentParser;
import com.lucky.common.rag.parse.ParsedDocument;
import com.lucky.common.rag.parse.TextSplitter;
import com.lucky.common.rag.storage.DocumentStorage;
import com.lucky.common.vector.model.VectorSpace;
import com.lucky.common.vector.spi.VectorStore;
import com.lucky.common.vector.config.VectorProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 文档重建索引的并发互斥与原子替换
 * <p>
 * 锁三件事：同一文档重复提交时后到的任务直接跳过；成功时通过 replaceDocument 原子切换分片；
 * 失败时保留旧索引统计并记录失败原因，不触碰旧分片。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class DocumentIndexServiceTest {

    private static final Long DOC_ID = 7L;
    private static final Long KB_ID = 1L;

    @Mock
    private AiDocumentMapper documentMapper;
    @Mock
    private AiKnowledgeBaseMapper knowledgeBaseMapper;
    @Mock
    private DocumentStorage documentStorage;
    @Mock
    private DocumentParser documentParser;
    @Mock
    private TextSplitter textSplitter;
    @Mock
    private EmbeddingService embeddingService;
    @Mock
    private VectorStore vectorStore;
    @Mock
    private VectorProperties vectorProperties;
    @Mock
    private RedissonClient redissonClient;
    @Mock
    private RLock lock;

    private DocumentIndexService indexService;

    @BeforeEach
    void setUp() {
        indexService = new DocumentIndexService(documentMapper, knowledgeBaseMapper, documentStorage,
            documentParser, textSplitter, embeddingService, vectorStore, vectorProperties, redissonClient);
    }

    @Test
    @DisplayName("同一文档已被其他任务锁定：直接跳过，不删写分片也不改文档状态")
    void skipsWhenDocumentLockHeldByAnotherTask() throws Exception {
        when(redissonClient.getLock("ai:doc:index:" + DOC_ID)).thenReturn(lock);
        when(lock.tryLock(0, TimeUnit.SECONDS)).thenReturn(false);

        indexService.index(DOC_ID);

        verifyNoInteractions(documentMapper, documentStorage, documentParser, textSplitter,
            embeddingService, vectorStore, vectorProperties);
        verify(lock, never()).unlock();
    }

    @Test
    @DisplayName("重建成功：通过 replaceDocument 原子替换分片，完成后释放锁并标记已就绪")
    void atomicReplacesChunksAndMarksReady() throws Exception {
        givenIndexInputs();
        when(lock.tryLock(0, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(vectorProperties.getTable()).thenReturn("ai_chunk");
        when(embeddingService.embedAll(2L, List.of("退款需在七日内申请"))).thenReturn(List.of(new float[]{0.1f, 0.2f}));

        indexService.index(DOC_ID);

        verify(vectorStore).replaceDocument(eq(new VectorSpace("ai_chunk_m2", 2)), eq(DOC_ID), eq(KB_ID), anyList());
        verify(vectorStore, never()).deleteByDoc(any(), anyLong());
        verify(vectorStore, never()).insertBatch(any(), anyList());
        verify(lock).unlock();
        AiDocument finalState = lastUpdatedDocument();
        assertThat(finalState.getParseStatus()).isEqualTo(DocParseStatus.READY.getCode());
        assertThat(finalState.getChunkCount()).isEqualTo(1);
        assertThat(finalState.getCharCount()).isEqualTo(9);
        assertThat(finalState.getErrorMsg()).isNull();
    }

    @Test
    @DisplayName("重建失败：记录失败原因但保留旧索引的分片统计，不删除旧分片")
    void keepsOldIndexWhenReplaceFails() throws Exception {
        givenIndexInputs();
        when(lock.tryLock(0, TimeUnit.SECONDS)).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(vectorProperties.getTable()).thenReturn("ai_chunk");
        when(embeddingService.embedAll(2L, List.of("退款需在七日内申请"))).thenReturn(List.of(new float[]{0.1f, 0.2f}));
        doThrow(new ServiceException("向量库写入失败"))
            .when(vectorStore).replaceDocument(any(), anyLong(), anyLong(), anyList());

        indexService.index(DOC_ID);

        verify(vectorStore, never()).deleteByDoc(any(), anyLong());
        verify(vectorStore, never()).insertBatch(any(), anyList());
        verify(lock).unlock();
        AiDocument finalState = lastUpdatedDocument();
        assertThat(finalState.getParseStatus()).isEqualTo(DocParseStatus.FAILED.getCode());
        assertThat(finalState.getErrorMsg()).contains("向量库写入失败");
        // 旧索引的统计信息保留，避免页面显示分片数被清空误导「旧数据已删除」
        assertThat(finalState.getChunkCount()).isEqualTo(5);
        assertThat(finalState.getCharCount()).isEqualTo(120);
    }

    private void givenIndexInputs() throws Exception {
        when(redissonClient.getLock("ai:doc:index:" + DOC_ID)).thenReturn(lock);
        AiDocument document = new AiDocument();
        document.setDocId(DOC_ID);
        document.setKbId(KB_ID);
        document.setDocName("售后政策.md");
        document.setStoragePath("ai-docs/7.md");
        document.setParseStatus(DocParseStatus.READY.getCode());
        document.setChunkCount(5);
        document.setCharCount(120);
        when(documentMapper.selectById(DOC_ID)).thenReturn(document);
        AiKnowledgeBase kb = new AiKnowledgeBase();
        kb.setKbId(KB_ID);
        kb.setEmbeddingModelId(2L);
        kb.setDimension(2);
        kb.setChunkSize(100);
        kb.setChunkOverlap(0);
        when(knowledgeBaseMapper.selectById(KB_ID)).thenReturn(kb);
        when(documentStorage.read("ai-docs/7.md")).thenReturn(new byte[]{1, 2});
        when(documentParser.parse(any(), eq("售后政策.md"))).thenReturn(new ParsedDocument("退款需在七日内申请", 9));
        when(textSplitter.split("退款需在七日内申请", 100, 0)).thenReturn(List.of("退款需在七日内申请"));
    }

    private AiDocument lastUpdatedDocument() {
        ArgumentCaptor<AiDocument> captor = ArgumentCaptor.forClass(AiDocument.class);
        verify(documentMapper, times(2)).updateById(captor.capture());
        return captor.getAllValues().get(1);
    }

}
