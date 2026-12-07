package com.lucky.ai.service.impl;

import com.lucky.ai.domain.AiDocument;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.enums.DocParseStatus;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.rag.index.DocumentIndexService;
import com.lucky.common.rag.storage.DocumentStorage;
import com.lucky.common.vector.VectorStore;
import com.lucky.common.vector.config.VectorProperties;
import com.lucky.common.core.exception.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.concurrent.RejectedExecutionException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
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

    private AiDocument document() {
        AiDocument document = new AiDocument();
        document.setDocId(DOC_ID);
        document.setKbId(KB_ID);
        document.setDocName("员工手册.pdf");
        return document;
    }

}
