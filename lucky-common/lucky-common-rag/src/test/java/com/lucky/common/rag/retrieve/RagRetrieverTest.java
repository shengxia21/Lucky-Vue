package com.lucky.common.rag.retrieve;

import com.lucky.common.rag.spi.EmbeddingProvider;

import com.lucky.common.vector.model.ChunkHit;
import com.lucky.common.vector.model.VectorSpace;
import com.lucky.common.vector.spi.VectorStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 混合检索的关键词抽取与 RRF 融合口径
 * <p>
 * 锁三件事：关键词召回传的是抽取后的关键词而不是整句；多 scope 的 RRF 名次按各 scope 内部计算；
 * 关键词命中但未进入向量召回的分片同样能进入结果。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class RagRetrieverTest {

    private static final int RRF_K = 60;
    private static final float[] QUERY_VECTOR = {1.0f, 0.0f};

    @Mock
    private VectorStore vectorStore;
    @Mock
    private ObjectProvider<EmbeddingProvider> embeddingProvider;

    private RagRetriever retriever() {
        when(embeddingProvider.getIfAvailable()).thenReturn((modelId, text) -> QUERY_VECTOR);
        return new RagRetriever(vectorStore, embeddingProvider);
    }

    @Test
    @DisplayName("关键词召回传入抽取后的关键词列表，关键词命中分片即使不在向量结果中也能召回")
    void keywordSearchReceivesExtractedKeywords() {
        RetrievalScope scope = scope(1L, List.of(10L, 11L));
        when(vectorStore.vectorSearch(eq(scope.space()), eq(scope.kbIds()), any(), anyInt()))
            .thenReturn(List.of(hit(1L, 0.9)));
        when(vectorStore.keywordSearch(eq(scope.space()), eq(scope.kbIds()), anyList(), anyInt()))
            .thenReturn(List.of(hit(2L, 1.0)));

        List<RagChunk> chunks = retriever().retrieve("订单 A1001 的退款流程是什么？", 5, List.of(scope));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> keywordsCaptor = ArgumentCaptor.forClass(List.class);
        verify(vectorStore).keywordSearch(eq(scope.space()), eq(scope.kbIds()), keywordsCaptor.capture(), anyInt());
        assertThat(keywordsCaptor.getValue()).contains("a1001", "订单", "退款", "流程");
        assertThat(keywordsCaptor.getValue()).doesNotContain("订单 A1001 的退款流程是什么？");

        // 向量第一名与关键词第一名同为 1/(K+1)，按分片ID稳定排序
        assertThat(chunks).extracting(RagChunk::chunkId).containsExactly(1L, 2L);
        RagChunk keywordOnly = chunks.get(1);
        assertThat(keywordOnly.keywordScore()).isEqualTo(1.0);
        assertThat(keywordOnly.vectorScore()).isZero();
        assertThat(keywordOnly.score()).isCloseTo(1.0 / (RRF_K + 1), within(1e-9));
    }

    @Test
    @DisplayName("多 scope 各自按内部名次做 RRF，后续 scope 的首名不被前面的召回条数稀释")
    void fusesEachScopeByItsOwnRank() {
        RetrievalScope scope1 = scope(1L, List.of(10L));
        RetrievalScope scope2 = scope(2L, List.of(20L));
        // scope1：向量召回 [1, 2]，关键词召回 [2]
        when(vectorStore.vectorSearch(eq(scope1.space()), eq(scope1.kbIds()), any(), anyInt()))
            .thenReturn(List.of(hit(1L, 0.9), hit(2L, 0.8)));
        when(vectorStore.keywordSearch(eq(scope1.space()), eq(scope1.kbIds()), anyList(), anyInt()))
            .thenReturn(List.of(hit(2L, 1.0)));
        // scope2：只有向量召回 [3]，它是 scope2 的第一名
        when(vectorStore.vectorSearch(eq(scope2.space()), eq(scope2.kbIds()), any(), anyInt()))
            .thenReturn(List.of(hit(3L, 0.7)));
        when(vectorStore.keywordSearch(eq(scope2.space()), eq(scope2.kbIds()), anyList(), anyInt()))
            .thenReturn(List.of());

        List<RagChunk> chunks = retriever().retrieve("订单退款流程", 10, List.of(scope1, scope2));

        assertThat(chunks).extracting(RagChunk::chunkId).containsExactly(2L, 1L, 3L);
        assertThat(scoreOf(chunks, 2L)).isCloseTo(1.0 / (RRF_K + 2) + 1.0 / (RRF_K + 1), within(1e-9));
        assertThat(scoreOf(chunks, 1L)).isCloseTo(1.0 / (RRF_K + 1), within(1e-9));
        // 若按旧口径把所有 scope 拼成一个列表，chunk3 会变成 1/(K+3)
        assertThat(scoreOf(chunks, 3L)).isCloseTo(1.0 / (RRF_K + 1), within(1e-9));
    }

    @Test
    @DisplayName("查询抽不出关键词时跳过关键词召回，检索退化为纯向量召回")
    void skipsKeywordSearchWhenNoKeyword() {
        RetrievalScope scope = scope(1L, List.of(10L));
        when(vectorStore.vectorSearch(eq(scope.space()), eq(scope.kbIds()), any(), anyInt()))
            .thenReturn(List.of(hit(1L, 0.9)));

        List<RagChunk> chunks = retriever().retrieve("？？！！", 5, List.of(scope));

        assertThat(chunks).extracting(RagChunk::chunkId).containsExactly(1L);
        verify(vectorStore, never()).keywordSearch(any(), anyList(), anyList(), anyInt());
    }

    private static double scoreOf(List<RagChunk> chunks, long chunkId) {
        return chunks.stream().filter(chunk -> chunk.chunkId() == chunkId)
            .findFirst().orElseThrow().score();
    }

    private static RetrievalScope scope(Long modelId, List<Long> kbIds) {
        return new RetrievalScope(modelId, new VectorSpace("ai_chunk_m" + modelId, 1024), kbIds);
    }

    private static ChunkHit hit(long chunkId, double score) {
        return new ChunkHit(chunkId, 10L, 100L + chunkId, 0, "分片内容 " + chunkId, score);
    }

}
