package com.lucky.common.agent.mcp;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.lucky.common.agent.config.AgentSecurityProperties;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.mcp.client.transport.McpTransport;
import dev.langchain4j.mcp.client.transport.http.StreamableHttpMcpTransport;
import dev.langchain4j.mcp.client.transport.stdio.StdioMcpTransport;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * MCP 传输构建器
 * <p>
 * 只负责把 {@link McpServerDefinition} 翻译成 LangChain4j 的传输实现，
 * 连接生命周期与工具装配分别由 {@link McpConnectionPool} 与业务侧负责。
 * <p>
 * 安全边界：stdio 命令必须命中配置的命令白名单，工作目录必须落在允许的根路径内，
 * 禁止通过环境变量注入动态库或解释器启动参数；默认白名单为空时禁止所有 stdio 服务。
 * 子进程仍以应用进程的操作系统账号运行，生产环境应通过容器或系统账号进一步降低权限。
 *
 * @author lucky
 */
public class McpTransportFactory {

    /**
     * stdio 启动命令的 JSON 对象写法中可用的键名
     */
    private static final String CMD_COMMAND = "command";
    private static final String CMD_ARGS = "args";
    private static final String CMD_ENV = "env";
    private static final String CMD_WORKING_DIRECTORY = "workingDirectory";

    private static final String TRANSPORT_STDIO = "stdio";
    private static final String TRANSPORT_HTTP = "http";

    /**
     * 环境变量名只允许常规标识符
     */
    private static final Pattern ENV_KEY_PATTERN = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");

    /**
     * 可用于劫持子进程加载行为的敏感环境变量（统一按大写比较）
     */
    private static final Set<String> FORBIDDEN_ENV_KEYS = Set.of(
        "LD_PRELOAD", "LD_LIBRARY_PATH", "LD_AUDIT", "DYLD_INSERT_LIBRARIES", "DYLD_LIBRARY_PATH",
        "DYLD_FRAMEWORK_PATH", "NODE_OPTIONS", "NODE_PATH", "PYTHONPATH", "PYTHONSTARTUP", "PYTHONHOME",
        "JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS", "CLASSPATH", "PATH"
    );

    /**
     * 可执行文件常见后缀，白名单比较时忽略
     */
    private static final List<String> EXECUTABLE_SUFFIXES = List.of(".exe", ".cmd", ".bat", ".com", ".sh", ".ps1");

    private final AgentSecurityProperties properties;

    public McpTransportFactory() {
        this(new AgentSecurityProperties());
    }

    public McpTransportFactory(AgentSecurityProperties properties) {
        this.properties = properties == null ? new AgentSecurityProperties() : properties;
    }

    /**
     * 构建传输
     *
     * @param server 服务定义
     */
    public McpTransport create(McpServerDefinition server) {
        String endpoint = server.endpoint();
        if (StringUtils.isBlank(endpoint)) {
            throw new ServiceException("MCP 服务未配置连接地址：" + server.code());
        }
        String transport = server.transport() == null ? TRANSPORT_HTTP : server.transport().trim().toLowerCase();
        if (TRANSPORT_STDIO.equals(transport)) {
            return buildStdioTransport(server, endpoint);
        }
        if (TRANSPORT_HTTP.equals(transport)) {
            return buildHttpTransport(server, endpoint);
        }
        throw new ServiceException("MCP 服务传输方式无法识别：" + server.transport());
    }

    /**
     * 构建 HTTP 传输
     * <p>
     * {@code headers} 原样作为每次请求的附加请求头，用于对接需要鉴权的服务，
     * 例如 {@code {"Authorization":"Bearer xxx","X-Api-Key":"yyy"}}。
     */
    private McpTransport buildHttpTransport(McpServerDefinition server, String endpoint) {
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
    private Map<String, String> parseHeaders(McpServerDefinition server) {
        if (StringUtils.isBlank(server.headers())) {
            return Map.of();
        }
        try {
            JSONObject json = JSONUtil.parseObj(server.headers());
            Map<String, String> headers = new LinkedHashMap<>();
            for (String key : json.keySet()) {
                Object value = json.get(key);
                if (value != null) {
                    headers.put(key, String.valueOf(value));
                }
            }
            return headers;
        } catch (Exception e) {
            throw new ServiceException("MCP 服务请求头格式非法，应为 JSON 对象：" + server.code());
        }
    }

    /**
     * 构建 stdio 传输
     * <p>
     * 相比只按空格切分命令，额外支持环境变量与工作目录，
     * 解决 Node/Python 脚本依赖 PATH、相对路径以及参数中含空格的问题。
     * 命令、环境变量与工作目录在校验通过后才会创建子进程。
     */
    private McpTransport buildStdioTransport(McpServerDefinition server, String endpoint) {
        StdioCommand stdioCommand = parseStdioCommand(server, endpoint);
        assertStdioCommandAllowed(server, stdioCommand.tokens().get(0));
        Map<String, String> environment = checkEnvironment(server, stdioCommand.environment());
        Path workingDirectory = null;
        if (StringUtils.isNotBlank(stdioCommand.workingDirectory())) {
            workingDirectory = resolveWorkingDirectory(server, stdioCommand.workingDirectory());
        }
        StdioMcpTransport.Builder builder = StdioMcpTransport.builder()
            .command(stdioCommand.tokens())
            .logEvents(false);
        if (!environment.isEmpty()) {
            builder.environment(environment);
        }
        if (workingDirectory != null) {
            builder.workingDirectory(workingDirectory);
        }
        return builder.build();
    }

    /**
     * 校验启动命令是否在配置白名单内
     */
    private void assertStdioCommandAllowed(McpServerDefinition server, String command) {
        List<String> allowed = properties.getStdioAllowedCommands();
        if (allowed == null || allowed.stream().allMatch(StringUtils::isBlank)) {
            throw new ServiceException("未配置 MCP stdio 命令白名单（lucky.ai.agent.stdio-allowed-commands），已拒绝启动："
                + server.code());
        }
        String executable = executableName(command);
        boolean matched = allowed.stream()
            .filter(StringUtils::isNotBlank)
            .map(entry -> executableName(entry.trim()))
            .anyMatch(executable::equals);
        if (!matched) {
            throw new ServiceException("MCP stdio 命令不在白名单中：" + command);
        }
    }

    /**
     * 提取可执行文件名并统一小写，忽略目录与常见可执行后缀
     */
    private String executableName(String command) {
        String normalized = command.trim().replace('\\', '/');
        int slash = normalized.lastIndexOf('/');
        String name = (slash >= 0 ? normalized.substring(slash + 1) : normalized).toLowerCase(Locale.ROOT);
        for (String suffix : EXECUTABLE_SUFFIXES) {
            if (name.endsWith(suffix) && name.length() > suffix.length()) {
                return name.substring(0, name.length() - suffix.length());
            }
        }
        return name;
    }

    /**
     * 校验环境变量：拒绝非法变量名、换行注入与可劫持子进程加载行为的敏感变量
     */
    private Map<String, String> checkEnvironment(McpServerDefinition server, Map<String, String> environment) {
        if (environment == null || environment.isEmpty()) {
            return Map.of();
        }
        Map<String, String> checked = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : environment.entrySet()) {
            String key = entry.getKey();
            if (key == null || !ENV_KEY_PATTERN.matcher(key).matches()) {
                throw new ServiceException("MCP stdio 环境变量名非法：" + server.code());
            }
            if (FORBIDDEN_ENV_KEYS.contains(key.toUpperCase(Locale.ROOT))) {
                throw new ServiceException("MCP stdio 不允许设置敏感环境变量：" + key + "（" + server.code() + "）");
            }
            String value = entry.getValue();
            if (value != null && (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\0') >= 0)) {
                throw new ServiceException("MCP stdio 环境变量值包含非法字符：" + key);
            }
            checked.put(key, value == null ? "" : value);
        }
        return checked;
    }

    /**
     * 校验并解析工作目录：必须落在配置的允许根路径下
     */
    private Path resolveWorkingDirectory(McpServerDefinition server, String directory) {
        Path candidate;
        try {
            candidate = Path.of(directory).toAbsolutePath().normalize();
        } catch (InvalidPathException e) {
            throw new ServiceException("MCP 服务工作目录非法：" + directory);
        }
        List<String> allowedRoots = properties.getStdioAllowedWorkingDirectories();
        if (allowedRoots == null || allowedRoots.stream().allMatch(StringUtils::isBlank)) {
            throw new ServiceException("未配置 MCP stdio 允许的工作目录（lucky.ai.agent.stdio-allowed-working-directories），已拒绝："
                + server.code());
        }
        for (String rootDir : allowedRoots) {
            if (StringUtils.isBlank(rootDir)) {
                continue;
            }
            try {
                Path root = Path.of(rootDir.trim()).toAbsolutePath().normalize();
                if (candidate.startsWith(root)) {
                    return candidate;
                }
            } catch (InvalidPathException ignored) {
                // 配置项非法时跳过，不影响其他合法目录
            }
        }
        throw new ServiceException("MCP 服务工作目录不在允许范围内：" + directory);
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
     */
    private StdioCommand parseStdioCommand(McpServerDefinition server, String endpoint) {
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
    private List<String> parseArrayTokens(McpServerDefinition server, String value) {
        try {
            return toTokens(server, JSONUtil.parseArray(value));
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new ServiceException("MCP 服务启动命令格式非法，应为 JSON 数组：" + server.code());
        }
    }

    /**
     * 解析 JSON 对象写法
     */
    private StdioCommand parseObjectCommand(McpServerDefinition server, String value) {
        JSONObject json;
        try {
            json = JSONUtil.parseObj(value);
        } catch (Exception e) {
            throw new ServiceException("MCP 服务启动命令格式非法，应为 JSON 对象：" + server.code());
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
    private List<String> toTokens(McpServerDefinition server, JSONArray array) {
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
    private void requireCommand(McpServerDefinition server, List<String> tokens) {
        if (tokens.isEmpty()) {
            throw new ServiceException("MCP 服务启动命令不能为空：" + server.code());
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
