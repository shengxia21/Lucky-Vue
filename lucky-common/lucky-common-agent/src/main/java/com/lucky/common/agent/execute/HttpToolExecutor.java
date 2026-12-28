package com.lucky.common.agent.execute;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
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

import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HTTP 工具执行器
 * <p>
 * 把模型的调用参数转成一次 HTTP 请求：
 * GET/DELETE 拼到查询串，POST/PUT/PATCH 作为 JSON 请求体。
 * URL 与请求头支持 {@code ${参数名}} 占位符。
 * <p>
 * 占位符替换后的最终地址与请求头都要经过 {@link HttpToolGuard} 校验：
 * 只允许白名单域名与公网地址，禁止重定向跟随，防止提示词注入放大为 SSRF 与 CR/LF 注入。
 *
 * @author lucky
 */
@Slf4j
public class HttpToolExecutor implements ToolExecutor {

    private static final String DEFAULT_METHOD = "POST";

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
        this.restClient = buildRestClient();
    }

    /**
     * 构建带超时的客户端
     * <p>
     * 默认的 RestClient.create() 没有超时，一旦上游不响应会永久阻塞，
     * 进而拖住整个智能体对话线程。
     * 同时关闭自动重定向：GET 默认会跟随 30x，可能被跳转到白名单之外或内网地址。
     */
    private static RestClient buildRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory() {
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
        JSONObject args;
        try {
            args = JSONUtil.parseObj(arguments);
        } catch (Exception e) {
            return "参数格式非法，应为 JSON 对象：" + arguments;
        }

        JSONObject config;
        try {
            config = JSONUtil.parseObj(StringUtils.isBlank(tool.config()) ? "{}" : tool.config());
        } catch (Exception e) {
            throw new ServiceException("工具配置格式非法：" + tool.code());
        }

        String rawUrl = config.getStr(ToolConfigKeys.URL);
        if (StringUtils.isBlank(rawUrl)) {
            throw new ServiceException("工具未配置调用地址：" + tool.code());
        }
        String url = replace(rawUrl, args);
        String methodName = StringUtils.isBlank(config.getStr(ToolConfigKeys.METHOD))
            ? DEFAULT_METHOD : config.getStr(ToolConfigKeys.METHOD).toUpperCase();
        HttpMethod method = HttpMethod.valueOf(methodName);
        boolean bodyMethod = HttpMethod.POST.equals(method) || HttpMethod.PUT.equals(method)
            || HttpMethod.PATCH.equals(method);

        if (!bodyMethod && !args.isEmpty()) {
            UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(url);
            for (Map.Entry<String, Object> entry : args.entrySet()) {
                builder.queryParam(entry.getKey(), entry.getValue());
            }
            url = builder.build().toUriString();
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
            RestClient.RequestBodySpec spec = restClient.method(method).uri(url);
            for (Map.Entry<String, String> entry : resolvedHeaders.entrySet()) {
                spec.header(entry.getKey(), entry.getValue());
            }
            if (bodyMethod) {
                spec.contentType(MediaType.APPLICATION_JSON).body(args.toString());
            }
            String body = spec.retrieve().body(String.class);
            return truncate(body == null ? "" : body);
        } catch (Exception e) {
            log.warn("HTTP 工具调用失败 tool={} url={} reason={}", tool.code(), url, e.getMessage());
            return "工具调用失败：" + e.getMessage();
        }
    }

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

    private String truncate(String value) {
        return value.length() <= ToolResultLimits.EXECUTOR_MAX_LENGTH
            ? value : value.substring(0, ToolResultLimits.EXECUTOR_MAX_LENGTH) + "...(truncated)";
    }

}
