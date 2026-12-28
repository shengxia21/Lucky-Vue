package com.lucky.ai.mcp;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.lucky.ai.agent.execute.GuardedToolExecutor;
import com.lucky.ai.domain.AiMcpServer;
import com.lucky.ai.enums.ToolRiskLevel;
import com.lucky.ai.mapper.AiMcpServerMapper;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import com.lucky.common.agent.mcp.McpConnectionPool;
import com.lucky.common.agent.mcp.McpServerDefinition;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.mcp.McpToolExecutor;
import dev.langchain4j.mcp.client.McpClient;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MCP 客户端管理
 * <p>
 * 连接与传输由 {@code lucky-common-agent} 的 {@link McpConnectionPool} 负责，
 * 本类只做业务侧的两件事：从 {@code ai_mcp_server} 读取服务定义、给工具套上审批与审计。
 * <p>
 * 装配时连接失败只跳过该服务，不影响其他工具——一个 MCP 服务不可用
 * 不应该让整个 Agent 瘫痪。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Service
@RequiredArgsConstructor
public class McpClientManager {

    private final AiMcpServerMapper serverMapper;
    private final AiToolInvocationMapper invocationMapper;
    private final McpConnectionPool connectionPool;

    /**
     * 服务ID 到服务编码的映射
     * <p>
     * 连接按服务编码缓存，而页面上的失效操作只有服务ID；
     * 删除服务后已查不到编码，因此必须在建连时记下来，
     * 否则旧连接永远关不掉。
     */
    private final Map<Long, String> serverCodes = new ConcurrentHashMap<>();

    /**
     * 服务ID 到服务定义的短缓存：每次工具调用都查库没有意义，配置变更经缓存失效广播清理
     */
    private final Map<Long, McpServerDefinition> definitions = new ConcurrentHashMap<>();

    /**
     * 装配指定 MCP 服务下的全部工具
     * <p>
     * 不同服务可能提供同名工具，后装配的直接覆盖会让调用被路由到意料之外的服务；
     * 这里按工具名去重，保留先装配的服务并记录告警。
     *
     * @param serverIds MCP 服务ID列表
     */
    public Map<ToolSpecification, ToolExecutor> assemble(List<Long> serverIds) {
        if (serverIds == null || serverIds.isEmpty()) {
            return Map.of();
        }
        Map<ToolSpecification, ToolExecutor> result = new LinkedHashMap<>();
        Map<String, Long> toolOwners = new LinkedHashMap<>();
        for (Long serverId : serverIds) {
            try {
                McpClient client = getClient(serverId);
                for (ToolSpecification spec : client.listTools()) {
                    Long owner = toolOwners.putIfAbsent(spec.name(), serverId);
                    if (owner != null) {
                        log.warn("MCP 工具重名，保留先装配的服务 tool={} keptServerId={} skippedServerId={}",
                            spec.name(), owner, serverId);
                        continue;
                    }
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
        return connectionPool.client(definition(serverId));
    }

    /**
     * 列举某个服务提供的工具，用于配置页预览
     */
    public List<ToolSpecification> listTools(Long serverId) {
        return connectionPool.listTools(definition(serverId));
    }

    /**
     * 失效连接，配置变更或服务删除后调用
     * <p>
     * 服务已被删除时查不到编码，只能依赖建连时记录的映射；
     * 没有记录说明从未建立过连接，无需处理。
     */
    public void invalidate(Long serverId) {
        definitions.remove(serverId);
        String serverCode = serverCodes.remove(serverId);
        if (serverCode != null) {
            connectionPool.invalidate(serverCode);
        }
    }

    /**
     * 读取服务定义（带短缓存），停用或不存在时直接拒绝建连
     */
    private McpServerDefinition definition(Long serverId) {
        McpServerDefinition cached = definitions.get(serverId);
        if (cached != null) {
            return cached;
        }
        AiMcpServer server = serverMapper.selectById(serverId);
        if (server == null || !SystemConstants.NORMAL.equals(server.getStatus())) {
            definitions.remove(serverId);
            throw new ServiceException("MCP 服务不存在或已停用：" + serverId);
        }
        serverCodes.put(serverId, server.getServerCode());
        McpServerDefinition definition = new McpServerDefinition(
            server.getServerCode(),
            server.getTransport(),
            server.getEndpoint(),
            server.getHeaders()
        );
        definitions.put(serverId, definition);
        return definition;
    }

}
