package com.lucky.common.agent.execute;

import com.lucky.common.agent.constant.ToolResultLimits;
import com.lucky.common.agent.tool.ToolDefinition;
import com.lucky.common.core.exception.ServiceException;
import com.sun.net.httpserver.HttpServer;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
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

    @Test
    @DisplayName("响应体超长：按上限流式截断并标记截断，不把整个响应读入内存")
    void truncatesOversizedResponseWhileStreaming() throws Exception {
        AtomicInteger received = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/large", exchange -> {
            received.incrementAndGet();
            try {
                byte[] body = "x".repeat(50_000).getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            } catch (IOException e) {
                // 客户端按上限读满后主动关闭连接，服务端写入中断属于预期
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            ToolDefinition tool = tool("{\"url\":\"http://127.0.0.1:" + port + "/large\",\"method\":\"GET\"}");
            HttpToolExecutor executor = new HttpToolExecutor(tool, permissiveGuard());

            String result = executor.execute(request("{}"), null);

            assertThat(result).hasSize(ToolResultLimits.EXECUTOR_MAX_LENGTH + "...(truncated)".length());
            assertThat(result).endsWith("...(truncated)");
            assertThat(received.get()).isEqualTo(1);
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("占位符与查询参数按 URI 组件编码，参数中的分隔符不会改变请求结构")
    void encodesUriPlaceholdersAndQueryValues() throws Exception {
        AtomicReference<String> rawPath = new AtomicReference<>();
        AtomicReference<String> rawQuery = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/echo", exchange -> {
            rawPath.set(exchange.getRequestURI().getRawPath());
            rawQuery.set(exchange.getRequestURI().getRawQuery());
            try {
                byte[] body = "ok".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            } catch (IOException e) {
                // 测试服务端写失败不影响断言
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            ToolDefinition tool = tool("{\"url\":\"http://127.0.0.1:" + port + "/echo/${code}\",\"method\":\"GET\"}");
            HttpToolExecutor executor = new HttpToolExecutor(tool, permissiveGuard());

            String result = executor.execute(request("{\"code\":\"a&b=c#d\"}"), null);

            assertThat(result).isEqualTo("ok");
            assertThat(rawPath.get()).isEqualTo("/echo/a%26b%3Dc%23d");
            assertThat(rawQuery.get()).isEqualTo("code=a%26b%3Dc%23d");
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("建连前二次校验：地址校验未通过时不发起实际连接")
    void revalidatesUrlBeforeOpeningConnection() throws Exception {
        AtomicInteger serverHits = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/ping", exchange -> {
            serverHits.incrementAndGet();
            try {
                exchange.sendResponseHeaders(200, 2);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write("ok".getBytes(StandardCharsets.UTF_8));
                }
            } catch (IOException e) {
                // 测试服务端写失败不影响断言
            }
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            AtomicInteger checks = new AtomicInteger();
            HttpToolGuard guard = new HttpToolGuard(List.of("127.0.0.1")) {
                @Override
                public void validateUrl(String url) {
                    // 第一次放行（请求前校验），第二次拒绝（建连前复检），模拟校验后 DNS 解析结果变化
                    if (checks.incrementAndGet() >= 2) {
                        throw new ServiceException("HTTP 工具地址不允许指向回环、私网或保留地址：127.0.0.1");
                    }
                }
            };
            ToolDefinition tool = tool("{\"url\":\"http://127.0.0.1:" + port + "/ping\",\"method\":\"GET\"}");
            HttpToolExecutor executor = new HttpToolExecutor(tool, guard);

            assertThatThrownBy(() -> executor.execute(request("{}"), null))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("HTTP 工具调用失败")
                .hasMessageContaining("回环");

            assertThat(checks.get()).isGreaterThanOrEqualTo(2);
            assertThat(serverHits.get()).isZero();
        } finally {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("调用参数不是合法 JSON 对象：抛出业务异常，与其他执行器的失败契约一致")
    void rejectsMalformedArguments() {
        ToolDefinition tool = tool("{\"url\":\"https://api.example.com/orders\",\"method\":\"GET\"}");
        HttpToolExecutor executor = new HttpToolExecutor(tool);

        assertThatThrownBy(() -> executor.execute(request("not-json"), null))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("参数格式非法");
    }

    /**
     * 跳过真实 DNS 与私网拦截：本机回环地址会被真实校验拒绝，这里聚焦执行器的请求与截断行为
     */
    private static HttpToolGuard permissiveGuard() {
        return new HttpToolGuard(List.of("127.0.0.1")) {
            @Override
            public void validateUrl(String url) {
            }
        };
    }

    private static ToolDefinition tool(String config) {
        return new ToolDefinition("http_tool", "HTTP 工具", "http", "描述", "[]", config);
    }

    private static ToolExecutionRequest request(String arguments) {
        return ToolExecutionRequest.builder().name("http_tool").arguments(arguments).build();
    }

}
