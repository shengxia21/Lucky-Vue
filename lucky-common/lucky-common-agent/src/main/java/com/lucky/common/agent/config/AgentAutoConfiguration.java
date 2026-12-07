package com.lucky.common.agent.config;

import com.lucky.common.agent.mcp.McpConnectionPool;
import com.lucky.common.agent.mcp.McpTransportFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 工具执行内核自动装配
 * <p>
 * 只装配与业务无关的原语：MCP 传输构建与连接池。
 * HTTP / 本地执行器由业务侧按工具定义创建，审批、审计、权限仍留在业务模块。
 *
 * @author lucky
 */
@AutoConfiguration
public class AgentAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public McpTransportFactory mcpTransportFactory() {
        return new McpTransportFactory();
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnMissingBean
    public McpConnectionPool mcpConnectionPool(McpTransportFactory transportFactory) {
        return new McpConnectionPool(transportFactory);
    }

}
