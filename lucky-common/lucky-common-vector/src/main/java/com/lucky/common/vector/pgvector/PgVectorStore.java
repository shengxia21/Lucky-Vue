package com.lucky.common.vector.pgvector;

import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.vector.model.ChunkHit;
import com.lucky.common.vector.model.ChunkVector;
import com.lucky.common.vector.model.VectorSpace;
import com.lucky.common.vector.VectorStore;
import com.lucky.common.vector.jdbc.VectorJdbcAccessor;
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
     * <p>
     * 与关键词抽取器的数量上限保持一致，存储层只做防御性截断，避免调用方绕过抽取器直接传入过多关键词。
     */
    private static final int MAX_KEYWORD_TERMS = 10;

    private final VectorProperties properties;
    private final JdbcTemplate jdbcTemplate;

    /**
     * 已确认建表的集合，键为「表名#维度」，避免每次读写都重复执行 DDL；
     * 维度必须参与键，否则同表名不同维度时会被误判为已就绪而跳过建表与维度校验。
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
        String readyKey = space.collection() + "#" + space.dimension();
        if (readySpaces.contains(readyKey)) {
            return;
        }
        if (!TABLE_NAME.matcher(space.collection()).matches()) {
            throw new IllegalArgumentException("向量表名非法：" + space.collection());
        }
        synchronized (this) {
            if (readySpaces.contains(readyKey)) {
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
            assertExistingDimension(space);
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
            readySpaces.add(readyKey);
            log.info("向量集合初始化完成：{}（维度 {}）", space.collection(), space.dimension());
        }
    }

    /**
     * 校验已存在表的向量列维度
     * <p>
     * 表已存在时 {@code CREATE TABLE IF NOT EXISTS} 是空操作，模型维度变化后不会自动改列，
     * 若不在这里拦截，错误会推迟到写入或检索阶段；缺列或表不存在时交给后续写入报错。
     */
    private void assertExistingDimension(VectorSpace space) {
        String actualType = jdbcTemplate.query(
            "SELECT format_type(atttypid, atttypmod) FROM pg_attribute "
                + "WHERE attrelid = to_regclass(?) AND attname = 'embedding' AND NOT attisdropped",
            rs -> rs.next() ? rs.getString(1) : null,
            space.collection());
        String expectedType = "vector(" + space.dimension() + ")";
        if (actualType != null && !expectedType.equals(actualType)) {
            throw new ServiceException("向量表 " + space.collection() + " 的维度与模型配置不一致：期望 "
                + expectedType + "，实际 " + actualType + "，请核对模型的向量维度或更换向量模型后重建知识库");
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
        insertRows(space, chunks);
    }

    /**
     * 原子替换某文档的全部分片
     * <p>
     * 先用负数临时标识写入新分片（kb_id 取负，检索过滤正数知识库时不可见），
     * 写入全部成功后再用一条 PostgreSQL 数据修改 CTE 同时删除旧分片、把新分片切换为正式标识；
     * 单条语句在数据库内原子执行，切换过程中检索要么看到旧版本、要么看到新版本，不会出现空窗或重复。
     * 任一阶段失败都会清理暂存分片，已就绪的旧分片保持不变。
     */
    @Override
    public void replaceDocument(VectorSpace space, long docId, long kbId, List<ChunkVector> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            throw new ServiceException("文档分片不能为空");
        }
        ensureSpace(space);
        long stagedDocId = stagedDocId(docId);
        long stagedKbId = stagedKbId(kbId);
        List<ChunkVector> staged = new ArrayList<>(chunks.size());
        for (ChunkVector chunk : chunks) {
            staged.add(new ChunkVector(
                chunk.chunkId(),
                stagedKbId,
                stagedDocId,
                chunk.chunkIndex(),
                chunk.content(),
                chunk.tokenCount(),
                chunk.meta(),
                chunk.embedding()
            ));
        }
        try {
            insertRows(space, staged);
            switchStaged(space, docId, kbId, stagedDocId, stagedKbId);
        } catch (RuntimeException e) {
            try {
                discardStaged(space, docId, kbId);
            } catch (Exception cleanupError) {
                log.warn("清理暂存分片失败 docId={} reason={}", docId, cleanupError.getMessage());
            }
            throw e;
        }
    }

    /**
     * 清理某文档的暂存分片（仅清理临时标识的行，不影响正式分片）
     */
    private void discardStaged(VectorSpace space, long docId, long kbId) {
        ensureSpace(space);
        jdbcTemplate.update("DELETE FROM " + space.collection() + " WHERE doc_id = ? AND kb_id = ?",
            stagedDocId(docId), stagedKbId(kbId));
    }

    private void insertRows(VectorSpace space, List<ChunkVector> chunks) {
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
     * 原子切换：删除旧分片并把暂存分片改为正式标识
     */
    private void switchStaged(VectorSpace space, long docId, long kbId, long stagedDocId, long stagedKbId) {
        String sql = "WITH removed AS (DELETE FROM " + space.collection()
            + " WHERE doc_id = ? AND kb_id = ?)"
            + " UPDATE " + space.collection()
            + " SET doc_id = ?, kb_id = ? WHERE doc_id = ? AND kb_id = ?";
        jdbcTemplate.update(sql, docId, kbId, docId, kbId, stagedDocId, stagedKbId);
    }

    /**
     * 暂存标识：对正数ID按位取反得到负数，与真实ID不会冲突；
     * 暂存行的 kb_id 取负，检索条件按正数知识库过滤时不会召回未完成的新分片。
     */
    static long stagedDocId(long docId) {
        return ~docId;
    }

    static long stagedKbId(long kbId) {
        return ~kbId;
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
