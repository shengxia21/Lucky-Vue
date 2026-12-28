package com.lucky.common.agent.mcp;

import com.lucky.common.agent.config.AgentSecurityProperties;
import com.lucky.common.core.exception.ServiceException;
import dev.langchain4j.mcp.client.transport.McpTransport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * MCP stdio 安全边界
 * <p>
 * stdio 会在服务端直接启动子进程，因此命令必须命中白名单、工作目录必须落在允许根路径下、
 * 环境变量不能包含可劫持子进程加载行为的敏感键；白名单留空时默认全部拒绝。
 *
 * @author lucky
 */
class McpTransportFactoryTest {

    @Test
    @DisplayName("命令不在白名单或白名单为空时拒绝创建 stdio 传输")
    void rejectsCommandOutsideAllowlist() {
        McpTransportFactory empty = new McpTransportFactory(new AgentSecurityProperties());
        assertThatThrownBy(() -> empty.create(stdio("bash -c \"id\"")))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("未配置 MCP stdio 命令白名单");

        McpTransportFactory factory = factory(List.of("node", "python"), List.of());
        assertThatThrownBy(() -> factory.create(stdio("bash -c \"id\"")))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("不在白名单中");
        assertThatThrownBy(() -> factory.create(stdio("sh /tmp/evil.sh")))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("不在白名单中");
    }

    @Test
    @DisplayName("命令命中白名单时允许创建，按可执行文件名匹配并忽略路径与后缀")
    void allowsWhitelistedCommand() {
        McpTransportFactory factory = factory(List.of("node"), List.of());

        McpTransport transport = factory.create(stdio("[\"C:/Program Files/nodejs/node.exe\",\"server.js\"]"));
        assertThat(transport).isNotNull();
        McpTransport json = factory.create(stdio(
            "{\"command\":\"node\",\"args\":[\"server.js\"],\"env\":{\"MCP_TOKEN\":\"abc\"}}"));
        assertThat(json).isNotNull();
    }

    @Test
    @DisplayName("stdio 对象写法允许空的参数数组，空命令仍被拒绝")
    void allowsEmptyArgsArrayInObjectCommand() {
        McpTransportFactory factory = factory(List.of("node"), List.of());

        assertThat(factory.create(stdio("{\"command\":\"node\",\"args\":[]}"))).isNotNull();
        assertThatThrownBy(() -> factory.create(stdio("{\"command\":[],\"args\":[\"server.js\"]}")))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("启动命令不能为空");
    }

    @Test
    @DisplayName("工作目录：未配置允许根路径时拒绝自定义目录，超出允许范围同样拒绝")
    void rejectsWorkingDirectoryOutsideAllowedRoots() {
        String base = Path.of(System.getProperty("java.io.tmpdir")).toAbsolutePath().toString();
        String allowedRoot = Path.of(base, "lucky-mcp-allowed").toString();
        String outside = Path.of(base, "lucky-mcp-outside").toString();
        String endpoint = "{\"command\":\"node\",\"args\":[\"server.js\"],\"workingDirectory\":\""
            + escapeJson(outside) + "\"}";

        McpTransportFactory noRoots = factory(List.of("node"), List.of());
        assertThatThrownBy(() -> noRoots.create(stdio(endpoint)))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("未配置 MCP stdio 允许的工作目录");

        McpTransportFactory factory = factory(List.of("node"), List.of(allowedRoot));
        assertThatThrownBy(() -> factory.create(stdio(endpoint)))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("不在允许范围内");

        String inside = Path.of(allowedRoot, "mcp-server").toString();
        McpTransport transport = factory.create(stdio(
            "{\"command\":\"node\",\"args\":[\"server.js\"],\"workingDirectory\":\"" + escapeJson(inside) + "\"}"));
        assertThat(transport).isNotNull();
    }

    @Test
    @DisplayName("环境变量：敏感键与非法名称、换行注入被拒绝")
    void rejectsDangerousEnvironmentVariables() {
        McpTransportFactory factory = factory(List.of("node"), List.of());

        assertThatThrownBy(() -> factory.create(stdio(
            "{\"command\":\"node\",\"args\":[\"server.js\"],\"env\":{\"NODE_OPTIONS\":\"--require /tmp/evil.js\"}}")))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("敏感环境变量");
        assertThatThrownBy(() -> factory.create(stdio(
            "{\"command\":\"node\",\"args\":[\"server.js\"],\"env\":{\"LD_PRELOAD\":\"/tmp/evil.so\"}}")))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("敏感环境变量");
        assertThatThrownBy(() -> factory.create(stdio(
            "{\"command\":\"node\",\"args\":[\"server.js\"],\"env\":{\"BAD=KEY\":\"v\"}}")))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("环境变量名非法");
        assertThatThrownBy(() -> factory.create(stdio(
            "{\"command\":\"node\",\"args\":[\"server.js\"],\"env\":{\"MCP_TOKEN\":\"a\\nb\"}}")))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("环境变量值包含非法字符");
    }

    private static McpTransportFactory factory(List<String> allowedCommands, List<String> allowedDirs) {
        AgentSecurityProperties properties = new AgentSecurityProperties();
        properties.setStdioAllowedCommands(allowedCommands);
        properties.setStdioAllowedWorkingDirectories(allowedDirs);
        return new McpTransportFactory(properties);
    }

    private static McpServerDefinition stdio(String endpoint) {
        return new McpServerDefinition("mcp-test", "stdio", endpoint, null);
    }

    private static String escapeJson(String value) {
        return value.replace("\\", "\\\\");
    }

}
