package com.lucky.ai.mcp;

import com.lucky.ai.agent.execute.GuardedToolExecutor;
import com.lucky.ai.domain.AiMcpServer;
import com.lucky.ai.mapper.AiMcpServerMapper;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import com.lucky.common.agent.mcp.McpConnectionPool;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.service.tool.ToolExecutor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * MCP 客户端管理
 * <p>
 * 不同服务可能提供同名工具，覆盖会让调用被路由到意料之外的服务；
 * 服务定义按需短缓存，但配置失效后必须重新读取。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class McpClientManagerTest {

    @Mock
    private AiMcpServerMapper serverMapper;
    @Mock
    private AiToolInvocationMapper invocationMapper;
    @Mock
    private McpConnectionPool connectionPool;
    @Mock
    private McpClient firstClient;
    @Mock
    private McpClient secondClient;

    @Test
    @DisplayName("装配工具：不同服务返回同名工具时保留先装配的服务，不静默覆盖")
    void assembleKeepsFirstToolWhenNamesCollide() {
        when(serverMapper.selectById(1L)).thenReturn(server(1L, "srv-a"));
        when(serverMapper.selectById(2L)).thenReturn(server(2L, "srv-b"));
        when(connectionPool.client(any())).thenReturn(firstClient, secondClient);
        when(firstClient.listTools()).thenReturn(List.of(spec("read_file", "来自 A")));
        when(secondClient.listTools()).thenReturn(List.of(spec("read_file", "来自 B"), spec("write_file", "写入")));
        McpClientManager manager = new McpClientManager(serverMapper, invocationMapper, connectionPool);

        Map<ToolSpecification, ToolExecutor> tools = manager.assemble(List.of(1L, 2L));

        assertThat(tools).hasSize(2);
        assertThat(tools.keySet()).extracting(ToolSpecification::name).containsExactly("read_file", "write_file");
        assertThat(tools.keySet().iterator().next().description()).isEqualTo("来自 A");
        assertThat(tools.values()).allMatch(GuardedToolExecutor.class::isInstance);
    }

    @Test
    @DisplayName("服务定义缓存：同一服务重复取客户端只查一次库，失效后重新加载")
    void cachesServerDefinitionUntilInvalidated() {
        when(serverMapper.selectById(1L)).thenReturn(server(1L, "srv-a"));
        when(connectionPool.client(any())).thenReturn(firstClient);
        McpClientManager manager = new McpClientManager(serverMapper, invocationMapper, connectionPool);

        manager.getClient(1L);
        manager.getClient(1L);
        verify(serverMapper, times(1)).selectById(1L);

        manager.invalidate(1L);
        manager.getClient(1L);
        verify(serverMapper, times(2)).selectById(1L);
        verify(connectionPool).invalidate("srv-a");
    }

    private AiMcpServer server(Long id, String code) {
        AiMcpServer server = new AiMcpServer();
        server.setServerId(id);
        server.setServerCode(code);
        server.setTransport("http");
        server.setEndpoint("https://mcp.example.com/" + code);
        server.setStatus("0");
        return server;
    }

    private ToolSpecification spec(String name, String description) {
        return ToolSpecification.builder().name(name).description(description).build();
    }

}
