package com.lucky.common.agent.execute;

import com.lucky.common.agent.tool.ToolDefinition;
import com.lucky.common.core.exception.ServiceException;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * HTTP 工具执行前的安全校验
 * <p>
 * 校验必须在真正发起连接之前完成：占位符替换后的最终主机不在白名单或协议非法时直接拒绝，
 * 默认构造（未注入白名单）时全部拒绝。
 *
 * @author lucky
 */
class HttpToolExecutorTest {

    @Test
    @DisplayName("占位符替换后的最终主机不在白名单时拒绝，不发起网络请求")
    void rejectsHostInjectedByPlaceholder() {
        ToolDefinition tool = tool("{\"url\":\"http://${host}/api/orders\",\"method\":\"GET\"}");
        HttpToolExecutor executor = new HttpToolExecutor(tool, new HttpToolGuard(List.of("api.example.com")));
        ToolExecutionRequest request = ToolExecutionRequest.builder()
            .name("http_tool")
            .arguments("{\"host\":\"127.0.0.1\"}")
            .build();

        assertThatThrownBy(() -> executor.execute(request, null))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("域名不在白名单中");
    }

    @Test
    @DisplayName("非 http/https 协议的工具地址拒绝执行")
    void rejectsNonHttpScheme() {
        ToolDefinition tool = tool("{\"url\":\"file:///etc/passwd\",\"method\":\"GET\"}");
        HttpToolExecutor executor = new HttpToolExecutor(tool, new HttpToolGuard(List.of("localhost")));

        assertThatThrownBy(() -> executor.execute(request("{}"), null))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("仅支持 http/https 协议");
    }

    @Test
    @DisplayName("未配置域名白名单时默认拒绝所有 HTTP 工具调用")
    void defaultExecutorDeniesAll() {
        ToolDefinition tool = tool("{\"url\":\"https://api.example.com/orders\",\"method\":\"GET\"}");
        HttpToolExecutor executor = new HttpToolExecutor(tool);

        assertThatThrownBy(() -> executor.execute(request("{}"), null))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("未配置 HTTP 工具域名白名单");
    }

    private static ToolDefinition tool(String config) {
        return new ToolDefinition("http_tool", "HTTP 工具", "http", "描述", "[]", config);
    }

    private static ToolExecutionRequest request(String arguments) {
        return ToolExecutionRequest.builder().name("http_tool").arguments(arguments).build();
    }

}
