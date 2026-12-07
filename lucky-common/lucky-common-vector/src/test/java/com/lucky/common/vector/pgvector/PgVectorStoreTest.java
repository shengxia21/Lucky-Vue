package com.lucky.common.vector.pgvector;

import com.lucky.common.vector.VectorSpace;
import com.lucky.common.vector.config.VectorJdbcAccessor;
import com.lucky.common.vector.config.VectorProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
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

    private List<String> executedSql() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate, atLeastOnce()).execute(captor.capture());
        return captor.getAllValues();
    }

}
