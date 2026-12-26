package com.lucky.common.vector.pgvector;

import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.vector.ChunkHit;
import com.lucky.common.vector.ChunkVector;
import com.lucky.common.vector.VectorSpace;
import com.lucky.common.vector.VectorStore;
import com.lucky.common.vector.config.VectorJdbcAccessor;
import com.lucky.common.vector.config.VectorProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * pgvector 实现
 * <p>
 * 直接使用 JdbcTemplate 操作 pgvector，避免 ORM 对 vector 类型映射的额外封装。
 * 每个 embedding 模型独占一个集合（物理表），表在首次使用时按模型声明的维度创建，
 * 因此不同维度的模型可以共存。
 * <p>
 * 所有查询都强制带上可见知识库范围，权限过滤在检索前完成。
 *
 * @author lucky
 */
@Slf4j
public class PgVectorStore implements VectorStore {

    private static final Pattern TABLE_NAME = Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_]*$");

    /**
     * pgvector 的 HNSW 索引对 vector 类型最多支持 2000 维，超过时建索引会直接报错。
     * 高维模型（如 2048 维）只能放弃索引走顺序扫描，否则整个集合初始化失败、知识库不可用。
     */
    private static final int HNSW_MAX_DIMENSION = 2000;

    /**
     * 关键词召回最多使用的关键词数量，避免拼出过大的 OR 条件
     */
    private static final int MAX_KEYWORD_TERMS = 10;

    private final VectorProperties properties;
    private final JdbcTemplate jdbcTemplate;

    /**
     * 已完成建表的集合，避免每次读写都重复执行 DDL
     */
    private final Set<String> readySpaces = ConcurrentHashMap.newKeySet();

    public PgVectorStore(VectorProperties properties, VectorJdbcAccessor vectorJdbcAccessor) {
        this.properties = properties;
        this.jdbcTemplate = vectorJdbcAccessor.jdbcTemplate();
    }

    /**
     * 确保集合（表与索引）存在
     * <p>
     * 建表失败直接抛出：集合不存在时写入与检索都没有意义，提前失败比返回空结果更利于定位。
     */
    @Override
    public void ensureSpace(VectorSpace space) {
        if (!properties.isEnabled()) {
            throw new ServiceException("向量库未启用，请检查 lucky.ai.vector.enabled 配置");
        }
        if (readySpaces.contains(space.collection())) {
            return;
        }
        if (!TABLE_NAME.matcher(space.collection()).matches()) {
            throw new IllegalArgumentException("向量表名非法：" + space.collection());
        }
        synchronized (this) {
            if (readySpaces.contains(space.collection())) {
                return;
            }
            jdbcTemplate.execute("CREATE EXTENSION IF NOT EXISTS vector");
            jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS %s (
                    chunk_id     bigint primary key,
                    kb_id        bigint not null,
                    doc_id       bigint not null,
                    chunk_index  int    not null,
                    content      text   not null,
                    token_count  int    default 0,
                    meta         jsonb,
                    embedding    vector(%d),
                    create_time  timestamp default now()
                )
                """.formatted(space.collection(), space.dimension()));
            jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_" + space.collection()
                + "_kb ON " + space.collection() + " (kb_id)");
            jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_" + space.collection()
                + "_doc ON " + space.collection() + " (doc_id)");
            if (space.dimension() <= HNSW_MAX_DIMENSION) {
                jdbcTemplate.execute("CREATE INDEX IF NOT EXISTS idx_" + space.collection()
                    + "_embedding ON " + space.collection()
                    + " USING hnsw (embedding vector_cosine_ops)");
            } else {
                // 维度超限时不建向量索引：检索结果仍然正确，只是走顺序扫描。
                // 这里不能抛异常，否则整张表都用不了；成本在检索耗时长体现，日志里给出可操作的提示。
                log.warn("向量维度 {} 超过 HNSW 索引上限 {}，集合 {} 跳过向量索引，检索将走顺序扫描；"
                        + "数据量大时建议改用不超过 {} 维的向量模型",
                    space.dimension(), HNSW_MAX_DIMENSION, space.collection(), HNSW_MAX_DIMENSION);
            }
            readySpaces.add(space.collection());
            log.info("向量集合初始化完成：{}（维度 {}）", space.collection(), space.dimension());
        }
    }

    /**
     * 批量写入分片
     */
    @Override
    public void insertBatch(VectorSpace space, List<ChunkVector> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return;
        }
        ensureSpace(space);
        String sql = "INSERT INTO " + space.collection()
            + " (chunk_id, kb_id, doc_id, chunk_index, content, token_count, meta, embedding)"
            + " VALUES (?, ?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS vector))";
        List<Object[]> args = new ArrayList<>(chunks.size());
        for (ChunkVector chunk : chunks) {
            args.add(new Object[]{
                chunk.chunkId(),
                chunk.kbId(),
                chunk.docId(),
                chunk.chunkIndex(),
                chunk.content(),
                chunk.tokenCount(),
                chunk.meta() == null ? "{}" : chunk.meta(),
                toVectorLiteral(chunk.embedding())
            });
        }
        jdbcTemplate.batchUpdate(sql, args);
    }

    /**
     * 按文档删除分片
     */
    @Override
    public int deleteByDoc(VectorSpace space, long docId) {
        ensureSpace(space);
        return jdbcTemplate.update("DELETE FROM " + space.collection() + " WHERE doc_id = ?", docId);
    }

    /**
     * 按知识库删除分片
     */
    @Override
    public int deleteByKb(VectorSpace space, long kbId) {
        ensureSpace(space);
        return jdbcTemplate.update("DELETE FROM " + space.collection() + " WHERE kb_id = ?", kbId);
    }

    /**
     * 统计知识库下的分片数
     */
    @Override
    public int countByKb(VectorSpace space, long kbId) {
        ensureSpace(space);
        Integer count = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM " + space.collection() + " WHERE kb_id = ?", Integer.class, kbId);
        return count == null ? 0 : count;
    }

    /**
     * 向量召回
     */
    @Override
    public List<ChunkHit> vectorSearch(VectorSpace space, List<Long> kbIds, float[] embedding, int topK) {
        if (kbIds == null || kbIds.isEmpty()) {
            return Collections.emptyList();
        }
        ensureSpace(space);
        String inClause = placeholders(kbIds.size());
        String sql = "SELECT chunk_id, kb_id, doc_id, chunk_index, content,"
            + " 1 - (embedding <=> CAST(? AS vector)) AS score"
            + " FROM " + space.collection()
            + " WHERE kb_id IN (" + inClause + ")"
            + " ORDER BY embedding <=> CAST(? AS vector) LIMIT ?";

        List<Object> args = new ArrayList<>(kbIds.size() + 3);
        args.add(toVectorLiteral(embedding));
        args.addAll(kbIds);
        args.add(toVectorLiteral(embedding));
        args.add(topK);

        return jdbcTemplate.query(sql, (rs, rowNum) -> new ChunkHit(
            rs.getLong("chunk_id"),
            rs.getLong("kb_id"),
            rs.getLong("doc_id"),
            rs.getInt("chunk_index"),
            rs.getString("content"),
            rs.getDouble("score")
        ), args.toArray());
    }

    /**
     * 关键词召回
     * <p>
     * 入参是调用方抽取好的关键词：对每个关键词做 ILIKE 匹配并按命中次数计分，
     * 任一关键词命中即可召回。不再拿整句做子串匹配，避免自然语言长问句几乎匹配不到内容。
     */
    @Override
    public List<ChunkHit> keywordSearch(VectorSpace space, List<Long> kbIds, List<String> keywords, int topK) {
        if (kbIds == null || kbIds.isEmpty() || keywords == null || keywords.isEmpty() || topK <= 0) {
            return Collections.emptyList();
        }
        List<String> terms = keywords.stream()
            .filter(keyword -> keyword != null && !keyword.isBlank())
            .map(String::trim)
            .distinct()
            .limit(MAX_KEYWORD_TERMS)
            .toList();
        if (terms.isEmpty()) {
            return Collections.emptyList();
        }
        ensureSpace(space);
        String inClause = placeholders(kbIds.size());
        String scoreExpr = terms.stream()
            .map(term -> "(CASE WHEN content ILIKE ? THEN 1 ELSE 0 END)")
            .collect(Collectors.joining(" + "));
        String keywordCondition = terms.stream()
            .map(term -> "content ILIKE ?")
            .collect(Collectors.joining(" OR ", "(", ")"));
        String sql = "SELECT chunk_id, kb_id, doc_id, chunk_index, content, (" + scoreExpr
            + ")::double precision AS score"
            + " FROM " + space.collection()
            + " WHERE kb_id IN (" + inClause + ") AND " + keywordCondition
            + " ORDER BY score DESC, chunk_id ASC LIMIT ?";

        List<Object> args = new ArrayList<>(terms.size() * 2 + kbIds.size() + 1);
        for (String term : terms) {
            args.add("%" + escapeLike(term) + "%");
        }
        args.addAll(kbIds);
        for (String term : terms) {
            args.add("%" + escapeLike(term) + "%");
        }
        args.add(topK);

        return jdbcTemplate.query(sql, (rs, rowNum) -> new ChunkHit(
            rs.getLong("chunk_id"),
            rs.getLong("kb_id"),
            rs.getLong("doc_id"),
            rs.getInt("chunk_index"),
            rs.getString("content"),
            rs.getDouble("score")
        ), args.toArray());
    }

    private String placeholders(int size) {
        return IntStream.range(0, size).mapToObj(i -> "?").collect(Collectors.joining(","));
    }

    private String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    /**
     * float 数组转 pgvector 字面量
     */
    private String toVectorLiteral(float[] vector) {
        StringBuilder builder = new StringBuilder(vector.length * 8 + 2);
        builder.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                builder.append(',');
            }
            builder.append(vector[i]);
        }
        builder.append(']');
        return builder.toString();
    }

}
