package com.lucky.ai.agent.mcp;

import com.lucky.ai.agent.execute.GuardedToolExecutor;
import com.lucky.ai.domain.AiMcpServer;
import com.lucky.ai.enums.McpTransportType;
import com.lucky.ai.enums.ToolRiskLevel;
import com.lucky.ai.mapper.AiMcpServerMapper;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.mcp.McpToolExecutor;
import dev.langchain4j.mcp.client.DefaultMcpClient;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.mcp.client.transport.McpTransport;
import dev.langchain4j.mcp.client.transport.http.StreamableHttpMcpTransport;
import dev.langchain4j.mcp.client.transport.stdio.StdioMcpTransport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MCP 客户端管理
 * <p>
 * 按服务缓存连接，避免每次对话都重新握手。连接失败只跳过该服务，
 * 不影响其他工具——一个 MCP 服务不可用不应该让整个 Agent 瘫痪。
 *
 * @author lucky
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class McpClientManager {

    private final AiMcpServerMapper serverMapper;
    private final AiToolInvocationMapper invocationMapper;

    private final Map<Long, McpClient> clients = new ConcurrentHashMap<>();

    /**
     * 装配指定 MCP 服务下的全部工具
     *
     * @param serverIds MCP 服务ID列表
     */
    public Map<ToolSpecification, ToolExecutor> assemble(List<Long> serverIds) {
        if (serverIds == null || serverIds.isEmpty()) {
            return Map.of();
        }
        Map<ToolSpecification, ToolExecutor> result = new LinkedHashMap<>();
        for (Long serverId : serverIds) {
            try {
                McpClient client = getClient(serverId);
                for (ToolSpecification spec : client.listTools()) {
                    ToolExecutor guarded = new GuardedToolExecutor(
                        spec.name(),
                        StringUtils.isBlank(spec.description()) ? spec.name() : spec.description(),
                        new McpToolExecutor(client),
                        ToolRiskLevel.MEDIUM,
                        invocationMapper
                    );
                    result.put(spec, guarded);
                }
            } catch (Exception e) {
                log.warn("MCP 服务不可用，已跳过 serverId={} reason={}", serverId, e.getMessage());
            }
        }
        return result;
    }

    /**
     * 获取（或建立）连接
     */
    public McpClient getClient(Long serverId) {
        McpClient cached = clients.get(serverId);
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            McpClient existing = clients.get(serverId);
            if (existing != null) {
                return existing;
            }
            McpClient created = createClient(serverId);
            clients.put(serverId, created);
            return created;
        }
    }

    /**
     * 列举某个服务提供的工具，用于配置页预览
     */
    public List<ToolSpecification> listTools(Long serverId) {
        return getClient(serverId).listTools();
    }

    /**
     * 失效连接，配置变更后调用
     */
    public void invalidate(Long serverId) {
        McpClient client = clients.remove(serverId);
        if (client != null) {
            try {
                client.close();
            } catch (Exception e) {
                log.warn("MCP 连接关闭失败 serverId={}", serverId, e);
            }
        }
    }

    private McpClient createClient(Long serverId) {
        AiMcpServer server = serverMapper.selectById(serverId);
        if (server == null || !SystemConstants.NORMAL.equals(server.getStatus())) {
            throw new ServiceException("MCP 服务不存在或已停用：" + serverId);
        }
        McpTransport transport = buildTransport(server);
        log.info("建立 MCP 连接 server={} transport={}", server.getServerCode(), server.getTransport());
        return DefaultMcpClient.builder()
            .key(server.getServerCode())
            .transport(transport)
            .build();
    }

    private McpTransport buildTransport(AiMcpServer server) {
        String endpoint = server.getEndpoint();
        if (StringUtils.isBlank(endpoint)) {
            throw new ServiceException("MCP 服务未配置连接地址：" + server.getServerCode());
        }
        McpTransportType transportType = McpTransportType.ofNullable(server.getTransport());
        if (transportType == null) {
            throw new ServiceException("MCP 服务传输方式无法识别：" + server.getTransport());
        }
        if (transportType == McpTransportType.STDIO) {
            List<String> command = new ArrayList<>(List.of(endpoint.trim().split("\\s+")));
            return StdioMcpTransport.builder()
                .command(command)
                .logEvents(false)
                .build();
        }
        return StreamableHttpMcpTransport.builder()
            .url(endpoint)
            .logRequests(false)
            .logResponses(false)
            .build();
    }

}
