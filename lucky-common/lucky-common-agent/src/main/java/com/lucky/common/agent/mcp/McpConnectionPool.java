package com.lucky.common.agent.mcp;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.mcp.client.DefaultMcpClient;
import dev.langchain4j.mcp.client.McpClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MCP 连接池
 * <p>
 * 按服务编码缓存连接，避免每次对话都重新握手；配置变更后由业务侧调用
 * {@link #invalidate(String)} 关闭旧连接。连接失败直接抛出，由调用方决定
 * 是跳过该服务还是让整次装配失败。
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
public class McpConnectionPool implements AutoCloseable {

    private final McpTransportFactory transportFactory;

    private final Map<String, McpClient> clients = new ConcurrentHashMap<>();

    /**
     * 获取（或建立）连接
     */
    public McpClient client(McpServerDefinition server) {
        McpClient cached = clients.get(server.code());
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            McpClient existing = clients.get(server.code());
            if (existing != null) {
                return existing;
            }
            McpClient created = createClient(server);
            clients.put(server.code(), created);
            return created;
        }
    }

    /**
     * 列举某个服务提供的工具，用于配置页预览与装配
     */
    public List<ToolSpecification> listTools(McpServerDefinition server) {
        return client(server).listTools();
    }

    /**
     * 失效连接，配置变更或服务删除后调用
     */
    public void invalidate(String serverCode) {
        McpClient client = clients.remove(serverCode);
        if (client != null) {
            try {
                client.close();
            } catch (Exception e) {
                log.warn("MCP 连接关闭失败 serverCode={}", serverCode, e);
            }
        }
    }

    @Override
    public void close() {
        clients.keySet().forEach(this::invalidate);
    }

    private McpClient createClient(McpServerDefinition server) {
        log.info("建立 MCP 连接 server={} transport={}", server.code(), server.transport());
        return DefaultMcpClient.builder()
            .key(server.code())
            .transport(transportFactory.create(server))
            .build();
    }

}
