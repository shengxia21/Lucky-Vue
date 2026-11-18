package com.lucky.ai.agent.mcp;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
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

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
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

    /**
     * stdio 启动命令的 JSON 对象写法中可用的键名
     */
    private static final String CMD_COMMAND = "command";
    private static final String CMD_ARGS = "args";
    private static final String CMD_ENV = "env";
    private static final String CMD_WORKING_DIRECTORY = "workingDirectory";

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
            return buildStdioTransport(server, endpoint);
        }
        return buildHttpTransport(server, endpoint);
    }

    /**
     * 构建 HTTP 传输
     * <p>
     * {@code headers} 原样作为每次请求的附加请求头，用于对接需要鉴权的服务，
     * 例如 {@code {"Authorization":"Bearer xxx","X-Api-Key":"yyy"}}。
     *
     * @param server   MCP 服务配置
     * @param endpoint 服务地址
     */
    private McpTransport buildHttpTransport(AiMcpServer server, String endpoint) {
        StreamableHttpMcpTransport.Builder builder = StreamableHttpMcpTransport.builder()
            .url(endpoint.trim())
            .logRequests(false)
            .logResponses(false);
        Map<String, String> headers = parseHeaders(server);
        if (!headers.isEmpty()) {
            builder.customHeaders(headers);
        }
        return builder.build();
    }

    /**
     * 解析请求头配置，格式非法时直接报错，避免鉴权失败被当成「服务不可用」
     */
    private Map<String, String> parseHeaders(AiMcpServer server) {
        if (StringUtils.isBlank(server.getHeaders())) {
            return Map.of();
        }
        try {
            JSONObject json = JSONUtil.parseObj(server.getHeaders());
            Map<String, String> headers = new LinkedHashMap<>();
            for (String key : json.keySet()) {
                Object value = json.get(key);
                if (value != null) {
                    headers.put(key, String.valueOf(value));
                }
            }
            return headers;
        } catch (Exception e) {
            throw new ServiceException("MCP 服务请求头格式非法，应为 JSON 对象：" + server.getServerCode());
        }
    }

    /**
     * 构建 stdio 传输
     * <p>
     * 相比只按空格切分命令，额外支持环境变量与工作目录，
     * 解决 Node/Python 脚本依赖 PATH、相对路径以及参数中含空格的问题。
     *
     * @param server   MCP 服务配置
     * @param endpoint 启动命令，支持三种写法，见 {@link #parseStdioCommand}
     */
    private McpTransport buildStdioTransport(AiMcpServer server, String endpoint) {
        StdioCommand stdioCommand = parseStdioCommand(server, endpoint);
        StdioMcpTransport.Builder builder = StdioMcpTransport.builder()
            .command(stdioCommand.tokens())
            .logEvents(false);
        if (!stdioCommand.environment().isEmpty()) {
            builder.environment(stdioCommand.environment());
        }
        if (StringUtils.isNotBlank(stdioCommand.workingDirectory())) {
            try {
                builder.workingDirectory(Path.of(stdioCommand.workingDirectory()));
            } catch (InvalidPathException e) {
                throw new ServiceException("MCP 服务工作目录非法：" + stdioCommand.workingDirectory());
            }
        }
        return builder.build();
    }

    /**
     * 解析 stdio 启动命令
     * <p>
     * 支持三种写法，按首字符自动识别：
     * <ol>
     *     <li>空格分隔（兼容历史配置）：{@code node D:/mcp/server.js}</li>
     *     <li>JSON 数组，参数含空格时使用：{@code ["node","D:/Program Files/mcp/server.js"]}</li>
     *     <li>JSON 对象，可配置环境变量与工作目录：
     *     {@code {"command":"node","args":["D:/a b/server.js"],"env":{"API_KEY":"xxx"},"workingDirectory":"D:/a b"}}</li>
     * </ol>
     *
     * @param server   MCP 服务配置，用于报错时定位
     * @param endpoint 启动命令原文
     */
    private StdioCommand parseStdioCommand(AiMcpServer server, String endpoint) {
        String value = endpoint.trim();
        if (value.startsWith("{")) {
            return parseObjectCommand(server, value);
        }
        if (value.startsWith("[")) {
            return new StdioCommand(parseArrayTokens(server, value), Map.of(), null);
        }
        List<String> tokens = new ArrayList<>();
        for (String token : value.split("\\s+")) {
            if (StringUtils.isNotBlank(token)) {
                tokens.add(token);
            }
        }
        requireCommand(server, tokens);
        return new StdioCommand(tokens, Map.of(), null);
    }

    /**
     * 解析 JSON 数组写法
     */
    private List<String> parseArrayTokens(AiMcpServer server, String value) {
        try {
            return toTokens(server, JSONUtil.parseArray(value));
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new ServiceException("MCP 服务启动命令格式非法，应为 JSON 数组：" + server.getServerCode());
        }
    }

    /**
     * 解析 JSON 对象写法
     */
    private StdioCommand parseObjectCommand(AiMcpServer server, String value) {
        JSONObject json;
        try {
            json = JSONUtil.parseObj(value);
        } catch (Exception e) {
            throw new ServiceException("MCP 服务启动命令格式非法，应为 JSON 对象：" + server.getServerCode());
        }

        List<String> tokens = new ArrayList<>();
        Object command = json.get(CMD_COMMAND);
        if (command instanceof JSONArray commandArray) {
            tokens.addAll(toTokens(server, commandArray));
        } else if (command != null) {
            tokens.add(String.valueOf(command));
        }
        JSONArray args = json.getJSONArray(CMD_ARGS);
        if (args != null) {
            tokens.addAll(toTokens(server, args));
        }
        requireCommand(server, tokens);

        Map<String, String> environment = new LinkedHashMap<>();
        JSONObject env = json.getJSONObject(CMD_ENV);
        if (env != null) {
            for (String key : env.keySet()) {
                Object envValue = env.get(key);
                if (envValue != null) {
                    environment.put(key, String.valueOf(envValue));
                }
            }
        }
        return new StdioCommand(tokens, environment, json.getStr(CMD_WORKING_DIRECTORY));
    }

    /**
     * JSON 数组转命令参数，空元素直接忽略
     */
    private List<String> toTokens(AiMcpServer server, JSONArray array) {
        List<String> tokens = new ArrayList<>();
        for (Object item : array) {
            if (item != null && StringUtils.isNotBlank(String.valueOf(item))) {
                tokens.add(String.valueOf(item));
            }
        }
        requireCommand(server, tokens);
        return tokens;
    }

    /**
     * 命令不能为空，空命令会让 ProcessBuilder 抛出难以理解的异常
     */
    private void requireCommand(AiMcpServer server, List<String> tokens) {
        if (tokens.isEmpty()) {
            throw new ServiceException("MCP 服务启动命令不能为空：" + server.getServerCode());
        }
    }

    /**
     * stdio 启动配置
     *
     * @param tokens           命令与参数
     * @param environment      环境变量
     * @param workingDirectory 工作目录，为空时继承当前进程
     */
    private record StdioCommand(List<String> tokens, Map<String, String> environment, String workingDirectory) {

    }

}
