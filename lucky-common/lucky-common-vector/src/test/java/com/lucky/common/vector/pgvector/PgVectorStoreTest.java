package com.lucky.common.vector.pgvector;

import com.lucky.common.vector.ChunkHit;
import com.lucky.common.vector.VectorSpace;
import com.lucky.common.vector.config.VectorJdbcAccessor;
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
import org.springframework.jdbc.core.RowMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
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

    private List<String> executedSql() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate, atLeastOnce()).execute(captor.capture());
        return captor.getAllValues();
    }

}
