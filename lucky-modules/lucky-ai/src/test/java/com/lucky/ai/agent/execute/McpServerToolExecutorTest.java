package com.lucky.ai.agent.execute;

import com.lucky.ai.mcp.McpClientManager;
import com.lucky.common.agent.tool.ToolDefinition;
import com.lucky.common.core.exception.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * MCP 工具执行器
 * <p>
 * 调用配置在装配期解析一次，配置缺失应尽早暴露，而不是等到模型真的调用时才失败。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class McpServerToolExecutorTest {

    @Mock
    private McpClientManager mcpClientManager;

    @Test
    @DisplayName("构造期解析配置：缺少 serverId 时直接拒绝")
    void rejectsMissingServerIdAtConstruction() {
        ToolDefinition tool = new ToolDefinition("mcp_tool", "MCP 工具", "mcp", "描述", "[]", "{}");

        assertThatThrownBy(() -> new McpServerToolExecutor(tool, mcpClientManager))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("serverId");
    }

    @Test
    @DisplayName("构造期解析配置：配置不是合法 JSON 时直接拒绝")
    void rejectsMalformedConfigAtConstruction() {
        ToolDefinition tool = new ToolDefinition("mcp_tool", "MCP 工具", "mcp", "描述", "[]", "not-json");

        assertThatThrownBy(() -> new McpServerToolExecutor(tool, mcpClientManager))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("配置格式非法");
    }

}
