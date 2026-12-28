package com.lucky.ai.rag.retrieve;

import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.domain.vo.RetrievedChunk;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.knowledge.KbAccessService;
import com.lucky.common.rag.retrieve.RagChunk;
import com.lucky.common.rag.retrieve.RagRetriever;
import com.lucky.common.rag.retrieve.RetrievalScope;
import com.lucky.common.vector.config.VectorProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 智能体多知识库检索
 * <p>
 * 智能体绑定的全部知识库都要参与检索，且仍需经过可见范围与资源授权过滤；
 * 同一向量模型下的多个知识库合并到同一个检索 scope，引用可来自任一知识库。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class HybridRetrieverTest {

    @Mock
    private AiKnowledgeBaseMapper knowledgeBaseMapper;
    @Mock
    private AiDocumentMapper documentMapper;
    @Mock
    private RagRetriever ragRetriever;
    @Mock
    private VectorProperties vectorProperties;
    @Mock
    private KbAccessService kbAccessService;

    private HybridRetriever retriever() {
        return new HybridRetriever(knowledgeBaseMapper, documentMapper, ragRetriever, vectorProperties, kbAccessService);
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("绑定多个知识库：全部进入检索范围，命中的分片可来自任一知识库")
    void retrievesFromAllBoundKnowledgeBases() {
        AiKnowledgeBase first = kb(10L, "产品手册", 1L, 1024);
        AiKnowledgeBase second = kb(11L, "售后政策", 1L, 1024);
        when(kbAccessService.visibleKnowledgeBases(List.of(10L, 11L))).thenReturn(List.of(first, second));
        when(vectorProperties.getTable()).thenReturn("ai_chunk");
        AtomicReference<List<RetrievalScope>> scopesRef = new AtomicReference<>();
        when(ragRetriever.retrieve(eq("怎么申请退款"), eq(5), anyList()))
            .thenAnswer(invocation -> {
                scopesRef.set((List<RetrievalScope>) invocation.getArgument(2));
                return List.of(
                    new RagChunk(100L, 10L, 200L, 0, "产品内容", 0.9, 0.8, 0.1),
                    new RagChunk(101L, 11L, 201L, 0, "售后内容", 0.8, 0.7, 0.1));
            });
        when(knowledgeBaseMapper.selectKbNameMap(Set.of(10L, 11L)))
            .thenReturn(Map.of(10L, "产品手册", 11L, "售后政策"));
        when(documentMapper.selectDocNameMap(Set.of(200L, 201L)))
            .thenReturn(Map.of(200L, "操作说明.md", 201L, "退款政策.md"));

        List<RetrievedChunk> chunks = retriever().retrieveIn("怎么申请退款", 5, List.of(10L, 11L));

        assertThat(scopesRef.get()).hasSize(1);
        RetrievalScope scope = scopesRef.get().get(0);
        assertThat(scope.embeddingModelId()).isEqualTo(1L);
        assertThat(scope.kbIds()).containsExactly(10L, 11L);
        assertThat(scope.space().collection()).isEqualTo("ai_chunk_m1");
        assertThat(chunks).extracting(RetrievedChunk::kbId).containsExactly(10L, 11L);
        assertThat(chunks).extracting(RetrievedChunk::kbName).containsExactly("产品手册", "售后政策");
        assertThat(chunks).extracting(RetrievedChunk::docName).containsExactly("操作说明.md", "退款政策.md");
    }

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("绑定的知识库中无权限或已停用的不参与检索，只保留可访问的知识库")
    void excludesInaccessibleKnowledgeBases() {
        AiKnowledgeBase accessible = kb(10L, "产品手册", 1L, 1024);
        when(kbAccessService.visibleKnowledgeBases(List.of(10L, 11L))).thenReturn(List.of(accessible));
        when(vectorProperties.getTable()).thenReturn("ai_chunk");
        AtomicReference<List<RetrievalScope>> scopesRef = new AtomicReference<>();
        when(ragRetriever.retrieve(eq("怎么申请退款"), eq(5), anyList()))
            .thenAnswer(invocation -> {
                scopesRef.set((List<RetrievalScope>) invocation.getArgument(2));
                return List.of();
            });

        assertThat(retriever().retrieveIn("怎么申请退款", 5, List.of(10L, 11L))).isEmpty();

        assertThat(scopesRef.get()).hasSize(1);
        assertThat(scopesRef.get().get(0).kbIds()).containsExactly(10L);
        verify(knowledgeBaseMapper, never()).selectKbNameMap(anyList());
        verifyNoInteractions(documentMapper);
    }

    @Test
    @DisplayName("召回条数：知识库配置的 topK 参与检索，多库取最大并限制在系统上限内")
    void appliesKnowledgeBaseTopK() {
        AiKnowledgeBase small = kb(10L, "产品手册", 1L, 1024);
        small.setTopK(8);
        AiKnowledgeBase large = kb(11L, "售后政策", 1L, 1024);
        large.setTopK(12);
        when(kbAccessService.visibleKnowledgeBases(List.of(10L, 11L))).thenReturn(List.of(small, large));
        when(vectorProperties.getTable()).thenReturn("ai_chunk");
        when(ragRetriever.retrieve(eq("怎么申请退款"), eq(12), anyList())).thenReturn(List.of());
        when(ragRetriever.retrieve(eq("怎么申请退款"), eq(20), anyList())).thenReturn(List.of());

        retriever().retrieveIn("怎么申请退款", 5, List.of(10L, 11L));
        retriever().retrieveIn("怎么申请退款", 30, List.of(10L, 11L));

        verify(ragRetriever).retrieve(eq("怎么申请退款"), eq(12), anyList());
        verify(ragRetriever).retrieve(eq("怎么申请退款"), eq(20), anyList());
    }

    @Test
    @DisplayName("绑定的知识库全部不可访问时返回空结果，不中断智能体对话")
    void returnsEmptyWhenNoKnowledgeBaseAccessible() {
        when(kbAccessService.visibleKnowledgeBases(List.of(10L, 11L))).thenReturn(List.of());

        assertThat(retriever().retrieveIn("怎么申请退款", 5, List.of(10L, 11L))).isEmpty();

        verify(ragRetriever, never()).retrieve(eq("怎么申请退款"), eq(5), anyList());
    }

    @Test
    @DisplayName("绑定列表为空时直接返回空结果")
    void returnsEmptyWhenNoBoundKnowledgeBase() {
        assertThat(retriever().retrieveIn("怎么申请退款", 5, List.of())).isEmpty();

        verifyNoInteractions(kbAccessService, ragRetriever);
    }

    private static AiKnowledgeBase kb(Long kbId, String name, Long embeddingModelId, int dimension) {
        AiKnowledgeBase kb = new AiKnowledgeBase();
        kb.setKbId(kbId);
        kb.setKbName(name);
        kb.setEmbeddingModelId(embeddingModelId);
        kb.setDimension(dimension);
        return kb;
    }

}
