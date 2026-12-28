package com.lucky.common.vector.config;

import com.lucky.common.vector.spi.VectorStore;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 向量库配置
 * <p>
 * 独立于业务主库的向量存储实例，仅存放分片内容与向量。
 * 当前实现为 PostgreSQL + pgvector，切换存储引擎时连接参数随实现调整。
 * <p>
 * 配置项前缀沿用 {@code lucky.ai.vector}，从业务模块下沉到内核后不需要改配置文件。
 *
 * @author lucky
 */
@Data
@ConfigurationProperties(prefix = "lucky.ai.vector")
public class VectorProperties {

    /**
     * 是否启用向量库
     */
    private boolean enabled = true;

    /**
     * 存储类型，对应 {@link VectorStore} 的具体实现
     * <p>
     * 当前仅提供 pgvector，新增实现时按该值做条件装配，业务层无需改动。
     */
    private String type = "pgvector";

    /**
     * JDBC 地址
     */
    private String url = "jdbc:postgresql://localhost:5432/postgres";

    /**
     * 用户名
     */
    private String username = "postgres";

    /**
     * 密码
     */
    private String password = "";

    /**
     * 分片表名前缀
     * <p>
     * 实际表名按向量模型隔离，形如 {@code ai_chunk_m2200000000000000004}，
     * 每个表的向量维度由对应模型声明，不再全局固定。
     */
    private String table = "ai_chunk";

    /**
     * 连接池大小
     */
    private int poolSize = 5;

    /**
     * 连接超时（毫秒）
     */
    private long connectionTimeout = 3000;

    /**
     * 是否启动时自动建表
     */
    private boolean autoInit = true;

}
