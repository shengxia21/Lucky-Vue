package com.lucky.ai.vector.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 向量库数据源配置
 * <p>
 * 使用独立连接池，不与业务主库共用。业务库故障时不影响检索，反之亦然。
 * 连接池始终创建但不做启动校验，{@code lucky.ai.vector.enabled=false} 时由
 * {@link com.lucky.ai.vector.VectorStore} 在调用入口拒绝，避免向量库不可用导致整个应用起不来。
 * <p>
 * 注意：这里不能向容器注册 {@link javax.sql.DataSource} 类型的 Bean。Spring Boot 的
 * {@code DataSourceAutoConfiguration}（{@code @ConditionalOnMissingBean(DataSource.class)}）
 * 与 dynamic-datasource 的 {@code DynamicDataSourceAutoConfiguration} 都带同样的条件，
 * 一旦本类暴露出 DataSource，业务主库 master 就不会被创建，MyBatis 会把向量库当作业务库，
 * 表现为所有业务表「不存在」。故连接池交由 {@link VectorJdbcAccessor} 私有持有。
 *
 * @author lucky
 */
@Configuration
@EnableConfigurationProperties(VectorProperties.class)
public class VectorConfig {

    @Bean(destroyMethod = "close")
    public VectorJdbcAccessor vectorJdbcAccessor(VectorProperties properties) {
        HikariConfig config = new HikariConfig();
        config.setPoolName("ai-vector-pool");
        config.setDriverClassName("org.postgresql.Driver");
        config.setJdbcUrl(properties.getUrl());
        config.setUsername(properties.getUsername());
        config.setPassword(properties.getPassword());
        config.setMaximumPoolSize(properties.getPoolSize());
        config.setConnectionTimeout(properties.getConnectionTimeout());
        config.setInitializationFailTimeout(-1);
        config.addDataSourceProperty("reWriteBatchedInserts", "true");
        return new VectorJdbcAccessor(new HikariDataSource(config));
    }

}
