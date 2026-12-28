package com.lucky.common.agent.execute;

import com.lucky.common.agent.support.ToolSupport;
import cn.hutool.json.JSONObject;
import com.lucky.common.agent.constant.ToolConfigKeys;
import com.lucky.common.agent.tool.ToolDefinition;
import com.lucky.common.agent.constant.ToolResultLimits;
import com.lucky.common.agent.constant.ToolTimeouts;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * HTTP 工具执行器
 * <p>
 * 把模型的调用参数转成一次 HTTP 请求：
 * GET/DELETE 拼到查询串，POST/PUT/PATCH 作为 JSON 请求体。
 * URL 与请求头支持 {@code ${参数名}} 占位符。
 * <p>
 * 占位符替换后的最终地址与请求头都要经过 {@link HttpToolGuard} 校验：
 * 只允许白名单域名与公网地址，禁止重定向跟随，防止提示词注入放大为 SSRF 与 CR/LF 注入。
 * <p>
 * 失败契约：参数非法、校验未通过与调用失败统一抛出 {@link ServiceException}（保留原始异常作为 cause），
 * 与本地 / MCP 执行器保持一致，由外层受控执行器转换为给模型的文本并按失败落审计。
 *
 * @author lucky
 */
@Slf4j
public class HttpToolExecutor implements ToolExecutor {

    private static final String DEFAULT_METHOD = "POST";

    /**
     * 按安全策略共享客户端：RestClient 构建开销不小且线程安全，同一套校验策略下没有必要每个执行器各建一个
     */
    private static final Map<HttpToolGuard, RestClient> CLIENT_CACHE = new ConcurrentHashMap<>();

    private final ToolDefinition tool;

    private final RestClient restClient;

    private final HttpToolGuard guard;

    /**
     * 未提供安全策略时默认拒绝所有 HTTP 调用，避免误用裸构造器绕过白名单
     */
    public HttpToolExecutor(ToolDefinition tool) {
        this(tool, new HttpToolGuard(List.of()));
    }

    public HttpToolExecutor(ToolDefinition tool, HttpToolGuard guard) {
        this.tool = tool;
        this.guard = guard == null ? new HttpToolGuard(List.of()) : guard;
        this.restClient = CLIENT_CACHE.computeIfAbsent(this.guard, HttpToolExecutor::buildRestClient);
    }

    /**
     * 构建带超时的客户端
     * <p>
     * 默认的 RestClient.create() 没有超时，一旦上游不响应会永久阻塞，
     * 进而拖住整个智能体对话线程。
     * 同时关闭自动重定向：GET 默认会跟随 30x，可能被跳转到白名单之外或内网地址。
     * <p>
     * 打开连接前再执行一次地址校验，缩短「校验通过到真正建连」之间的时间窗，
     * 降低 DNS 重绑定把请求指向内网或本机的风险。
     */
    private static RestClient buildRestClient(HttpToolGuard guard) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory() {
            @Override
            protected HttpURLConnection openConnection(URL url, Proxy proxy) throws IOException {
                guard.validateUrl(url.toString());
                return super.openConnection(url, proxy);
            }

            @Override
            protected void prepareConnection(HttpURLConnection connection, String httpMethod) throws IOException {
                super.prepareConnection(connection, httpMethod);
                connection.setInstanceFollowRedirects(false);
            }
        };
        factory.setConnectTimeout(ToolTimeouts.CONNECT_TIMEOUT_MS);
        factory.setReadTimeout(ToolTimeouts.READ_TIMEOUT_MS);
        return RestClient.builder().requestFactory(factory).build();
    }

    @Override
    public String execute(ToolExecutionRequest request, Object memoryId) {
        String arguments = StringUtils.isBlank(request.arguments()) ? "{}" : request.arguments();
        JSONObject args = ToolSupport.parseJsonObjectOrNull(arguments);
        if (args == null) {
            throw new ServiceException("参数格式非法，应为 JSON 对象：" + arguments);
        }
        JSONObject config = ToolSupport.parseJsonObjectOrDefault(tool.config(),
            "工具配置格式非法：" + tool.code());

        String rawUrl = config.getStr(ToolConfigKeys.URL);
        if (StringUtils.isBlank(rawUrl)) {
            throw new ServiceException("工具未配置调用地址：" + tool.code());
        }
        String url = replaceUrl(rawUrl, args);
        String methodName = StringUtils.isBlank(config.getStr(ToolConfigKeys.METHOD))
            ? DEFAULT_METHOD : config.getStr(ToolConfigKeys.METHOD).toUpperCase(Locale.ROOT);
        HttpMethod method = HttpMethod.valueOf(methodName);
        boolean bodyMethod = HttpMethod.POST.equals(method) || HttpMethod.PUT.equals(method)
            || HttpMethod.PATCH.equals(method);

        if (!bodyMethod && !args.isEmpty()) {
            UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(url);
            for (Map.Entry<String, Object> entry : args.entrySet()) {
                // 参数值按 URI 组件编码，避免 &、# 等字符改变查询串结构
                builder.queryParam(entry.getKey(), encodeUriValue(entry.getValue()));
            }
            url = builder.build(true).toUriString();
        }

        JSONObject headers = config.getJSONObject(ToolConfigKeys.HEADERS);
        Map<String, String> resolvedHeaders = new LinkedHashMap<>();
        if (headers != null) {
            for (String key : headers.keySet()) {
                resolvedHeaders.put(key, replace(headers.getStr(key), args));
            }
        }
        // 占位符替换后再校验最终地址与请求头，防止模型生成的参数改变主机或注入换行
        guard.validateHeaders(resolvedHeaders);
        guard.validateUrl(url);

        try {
            // 以已编码的 URI 发起请求，避免客户端把 %xx 二次编码或把参数里的 {} 当作模板变量
            URI target = URI.create(url);
            RestClient.RequestBodySpec spec = restClient.method(method).uri(target);
            for (Map.Entry<String, String> entry : resolvedHeaders.entrySet()) {
                spec.header(entry.getKey(), entry.getValue());
            }
            if (bodyMethod) {
                spec.contentType(MediaType.APPLICATION_JSON).body(args.toString());
            }
            // 按上限流式读取响应：先整包读成字符串再截断，上游返回超大响应时会打爆堆内存
            return spec.exchange((httpRequest, response) -> {
                if (response.getStatusCode().isError()) {
                    throw new IllegalStateException("HTTP " + response.getStatusCode().value()
                        + (StringUtils.isBlank(response.getStatusText()) ? "" : " " + response.getStatusText()));
                }
                return readLimited(response.getBody(), ToolResultLimits.EXECUTOR_MAX_LENGTH);
            });
        } catch (Exception e) {
            log.warn("HTTP 工具调用失败 tool={} url={} reason={}", tool.code(), url, e.getMessage());
            // 统一失败契约：抛出业务异常，由外层受控执行器转为模型可见文本并按失败落审计
            throw new ServiceException("HTTP 工具调用失败：" + e.getMessage(), e);
        }
    }

    /**
     * 从响应流中按上限读取文本，超出部分直接丢弃，不再把整个响应读入内存
     */
    static String readLimited(InputStream body, int maxChars) throws IOException {
        if (body == null) {
            return "";
        }
        StringBuilder builder = new StringBuilder(Math.min(maxChars, 1024));
        boolean truncated = false;
        try (Reader reader = new InputStreamReader(body, StandardCharsets.UTF_8)) {
            char[] buffer = new char[1024];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                int remaining = maxChars - builder.length();
                if (remaining <= 0) {
                    truncated = true;
                    break;
                }
                if (read > remaining) {
                    builder.append(buffer, 0, remaining);
                    truncated = true;
                    break;
                }
                builder.append(buffer, 0, read);
            }
        }
        return truncated ? builder + ToolSupport.TRUNCATED_SUFFIX : builder.toString();
    }

    /**
     * URL 占位符替换：取值按 URI 组件编码，防止模型参数注入查询串分隔符或路径穿越
     */
    private String replaceUrl(String template, JSONObject args) {
        if (template == null) {
            return "";
        }
        String result = template;
        for (String key : args.keySet()) {
            Object value = args.get(key);
            result = result.replace("${" + key + "}", encodeUriValue(value));
        }
        return result;
    }

    private String encodeUriValue(Object value) {
        return value == null ? "" : UriUtils.encode(String.valueOf(value), StandardCharsets.UTF_8);
    }

    /**
     * 请求头占位符替换：请求头不做 URL 编码，取值合法性由 {@link HttpToolGuard#validateHeaders} 校验
     */
    private String replace(String template, JSONObject args) {
        if (template == null) {
            return "";
        }
        String result = template;
        for (String key : args.keySet()) {
            Object value = args.get(key);
            result = result.replace("${" + key + "}", value == null ? "" : String.valueOf(value));
        }
        return result;
    }

}
