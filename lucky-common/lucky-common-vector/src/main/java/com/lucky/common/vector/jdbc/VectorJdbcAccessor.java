package com.lucky.common.vector.jdbc;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 向量库 JDBC 访问入口
 * <p>
 * 刻意不实现 {@link javax.sql.DataSource}，也不继承 {@link JdbcTemplate}：
 * 容器中一旦出现 DataSource 类型的 Bean，Spring Boot 的 DataSourceAutoConfiguration
 * 与 dynamic-datasource 的主数据源装配都会因「已存在」而退让；出现 JdbcOperations
 * 类型的 Bean 则会顶掉 JdbcTemplateAutoConfiguration。连接池因此由本对象私有持有，
 * 对外只按需给出 JdbcTemplate。
 *
 * @author lucky
 */
public class VectorJdbcAccessor implements AutoCloseable {

    private final HikariDataSource dataSource;

    private final JdbcTemplate jdbcTemplate;

    public VectorJdbcAccessor(HikariDataSource dataSource) {
        this.dataSource = dataSource;
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

    /**
     * 向量库专用 JdbcTemplate，与业务主库完全隔离
     */
    public JdbcTemplate jdbcTemplate() {
        return jdbcTemplate;
    }

    @Override
    public void close() {
        dataSource.close();
    }

}
