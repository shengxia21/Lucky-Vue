package com.lucky.common.vector.pgvector;

import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.vector.model.ChunkHit;
import com.lucky.common.vector.model.ChunkVector;
import com.lucky.common.vector.model.VectorSpace;
import com.lucky.common.vector.jdbc.VectorJdbcAccessor;
import com.lucky.common.vector.config.VectorProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.jdbc.core.RowMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 向量集合初始化
 * <p>
 * pgvector 的 HNSW 索引对 vector 类型有 2000 维上限，超限会直接抛错。
 * 这里锁住边界行为：超限时跳过索引而不是让整个集合初始化失败，
 * 否则高维模型（如 2048 维）会让知识库完全不可用。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PgVectorStoreTest {

    @Mock
    private VectorProperties properties;
    @Mock
    private VectorJdbcAccessor accessor;
    @Mock
    private JdbcTemplate jdbcTemplate;

    private PgVectorStore vectorStore;

    @BeforeEach
    void setUp() {
        when(properties.isEnabled()).thenReturn(true);
        when(accessor.jdbcTemplate()).thenReturn(jdbcTemplate);
        vectorStore = new PgVectorStore(properties, accessor);
    }

    @Test
    @DisplayName("超过 2000 维：跳过 HNSW 索引，集合仍可正常初始化")
    void skipsHnswIndexWhenDimensionExceedsLimit() {
        vectorStore.ensureSpace(new VectorSpace("ai_chunk_m2048", 2048));

        assertThat(executedSql()).noneMatch(sql -> sql.contains("USING hnsw"));
    }

    @Test
    @DisplayName("2000 维以内：照常创建 HNSW 向量索引")
    void createsHnswIndexWithinLimit() {
        vectorStore.ensureSpace(new VectorSpace("ai_chunk_m1024", 1024));

        assertThat(executedSql()).anyMatch(sql -> sql.contains("USING hnsw") && sql.contains("vector_cosine_ops"));
    }

    @Test
    @DisplayName("同表名不同维度：不命中就绪缓存，已有表维度与配置不一致时直接报错")
    void mismatchedExistingDimensionIsRejected() {
        when(jdbcTemplate.query(anyString(), ArgumentMatchers.<ResultSetExtractor<String>>any(), any(Object[].class)))
            .thenReturn("vector(1024)");

        assertThatThrownBy(() -> vectorStore.ensureSpace(new VectorSpace("ai_chunk_m1536", 1536)))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("维度与模型配置不一致");
    }

    @Test
    @DisplayName("同一集合同一维度：确认就绪后重复调用不再执行 DDL")
    void readySpaceSkipsRepeatedDdl() {
        when(jdbcTemplate.query(anyString(), ArgumentMatchers.<ResultSetExtractor<String>>any(), any(Object[].class)))
            .thenReturn("vector(1024)");
        VectorSpace space = new VectorSpace("ai_chunk_m1024", 1024);

        vectorStore.ensureSpace(space);
        List<String> afterFirst = executedSql();
        vectorStore.ensureSpace(space);

        assertThat(executedSql()).hasSize(afterFirst.size());
    }

    @Test
    @DisplayName("关键词召回：按关键词列表做 OR 匹配并按命中次数排序，不再拿整句做子串匹配")
    void keywordSearchMatchesAnyExtractedKeyword() {
        VectorSpace space = new VectorSpace("ai_chunk_m1024", 1024);

        vectorStore.keywordSearch(space, List.of(10L, 11L), List.of("a1001", "退款", "流程"), 20);

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> argsCaptor = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).query(sqlCaptor.capture(),
            ArgumentMatchers.<RowMapper<ChunkHit>>any(), argsCaptor.capture());
        String sql = sqlCaptor.getValue();
        assertThat(sql).contains("(CASE WHEN content ILIKE ? THEN 1 ELSE 0 END)"
                + " + (CASE WHEN content ILIKE ? THEN 1 ELSE 0 END)"
                + " + (CASE WHEN content ILIKE ? THEN 1 ELSE 0 END)")
            .contains("WHERE kb_id IN (?,?) AND (content ILIKE ? OR content ILIKE ? OR content ILIKE ?)")
            .contains("ORDER BY score DESC");
        assertThat(argsCaptor.getValue()).containsExactly(
            "%a1001%", "%退款%", "%流程%",
            10L, 11L,
            "%a1001%", "%退款%", "%流程%",
            20);
    }

    @Test
    @DisplayName("关键词为空时不访问数据库，直接返回空列表")
    void keywordSearchReturnsEmptyWithoutKeywords() {
        VectorSpace space = new VectorSpace("ai_chunk_m1024", 1024);

        assertThat(vectorStore.keywordSearch(space, List.of(10L), List.of(), 20)).isEmpty();

        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    @DisplayName("原子替换：新分片先以暂存标识写入，再用单条 CTE 原子切换并清理旧分片")
    @SuppressWarnings("unchecked")
    void replaceDocumentWritesStagedThenSwitchesAtomically() {
        VectorSpace space = new VectorSpace("ai_chunk_m1024", 1024);
        List<ChunkVector> chunks = List.of(testChunk(1001L, 1L, 7L));

        vectorStore.replaceDocument(space, 7L, 1L, chunks);

        ArgumentCaptor<String> insertSql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<List<Object[]>> rowsCaptor = ArgumentCaptor.forClass(List.class);
        verify(jdbcTemplate).batchUpdate(insertSql.capture(), rowsCaptor.capture());
        assertThat(insertSql.getValue()).contains("INSERT INTO ai_chunk_m1024");
        Object[] row = rowsCaptor.getValue().get(0);
        assertThat(row[0]).isEqualTo(1001L);
        // 暂存行的知识库与文档使用按位取反的负数标识：检索按正数知识库过滤，不会召回未完成的新分片
        assertThat(row[1]).isEqualTo(~1L);
        assertThat(row[2]).isEqualTo(~7L);

        ArgumentCaptor<String> switchSql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> switchArgs = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).update(switchSql.capture(), switchArgs.capture());
        assertThat(switchSql.getValue())
            .contains("WITH removed AS (DELETE FROM ai_chunk_m1024 WHERE doc_id = ? AND kb_id = ?)")
            .contains("UPDATE ai_chunk_m1024 SET doc_id = ?, kb_id = ? WHERE doc_id = ? AND kb_id = ?");
        assertThat(switchArgs.getValue()).containsExactly(7L, 1L, 7L, 1L, ~7L, ~1L);
    }

    @Test
    @DisplayName("原子替换：新分片写入失败时清理暂存分片，不删除已就绪的旧分片")
    void replaceDocumentKeepsOldChunksWhenInsertFails() {
        VectorSpace space = new VectorSpace("ai_chunk_m1024", 1024);
        List<ChunkVector> chunks = List.of(testChunk(1001L, 1L, 7L));
        when(jdbcTemplate.batchUpdate(anyString(), anyList())).thenThrow(new RuntimeException("pg down"));

        assertThatThrownBy(() -> vectorStore.replaceDocument(space, 7L, 1L, chunks))
            .isInstanceOf(RuntimeException.class)
            .hasMessageContaining("pg down");

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> argsCaptor = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).update(sqlCaptor.capture(), argsCaptor.capture());
        assertThat(sqlCaptor.getValue()).contains("DELETE FROM ai_chunk_m1024 WHERE doc_id = ? AND kb_id = ?");
        assertThat(argsCaptor.getValue()).containsExactly(~7L, ~1L);
        assertThat(sqlCaptor.getAllValues()).noneMatch(sql -> sql.contains("WITH removed AS"));
    }

    @Test
    @DisplayName("原子替换：切换语句失败时同样清理暂存分片并上抛异常")
    void replaceDocumentDiscardsStagedWhenSwitchFails() {
        VectorSpace space = new VectorSpace("ai_chunk_m1024", 1024);
        List<ChunkVector> chunks = List.of(testChunk(1001L, 1L, 7L));
        when(jdbcTemplate.update(anyString(), any(Object[].class)))
            .thenThrow(new RuntimeException("switch failed"))
            .thenReturn(1);

        assertThatThrownBy(() -> vectorStore.replaceDocument(space, 7L, 1L, chunks))
            .isInstanceOf(RuntimeException.class)
            .hasMessageContaining("switch failed");

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate, org.mockito.Mockito.times(2)).update(sqlCaptor.capture(), any(Object[].class));
        assertThat(sqlCaptor.getAllValues().get(0)).contains("WITH removed AS");
        assertThat(sqlCaptor.getAllValues().get(1)).contains("DELETE FROM ai_chunk_m1024 WHERE doc_id = ? AND kb_id = ?");
    }

    private static ChunkVector testChunk(long chunkId, long kbId, long docId) {
        return new ChunkVector(chunkId, kbId, docId, 0, "分片内容", 4, null, new float[]{0.1f, 0.2f});
    }

    private List<String> executedSql() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate, atLeastOnce()).execute(captor.capture());
        return captor.getAllValues();
    }

}
