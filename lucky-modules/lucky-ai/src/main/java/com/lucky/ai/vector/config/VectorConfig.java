package com.lucky.ai.vector.config;

import com.lucky.ai.vector.VectorStore;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * 向量库数据源配置
 * <p>
 * 使用独立连接池，不与业务主库共用。业务库故障时不影响检索，反之亦然。
 * 连接池始终创建但不做启动校验，{@code lucky.ai.vector.enabled=false} 时由
 * {@link VectorStore} 在调用入口拒绝，避免向量库不可用导致整个应用起不来。
 *
 * @author lucky
 */
@Configuration
@EnableConfigurationProperties(VectorProperties.class)
public class VectorConfig {

    @Bean(name = "vectorDataSource", destroyMethod = "close")
    public DataSource vectorDataSource(VectorProperties properties) {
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
        return new HikariDataSource(config);
    }

    @Bean(name = "vectorJdbcTemplate")
    public JdbcTemplate vectorJdbcTemplate(@Qualifier("vectorDataSource") DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

}
