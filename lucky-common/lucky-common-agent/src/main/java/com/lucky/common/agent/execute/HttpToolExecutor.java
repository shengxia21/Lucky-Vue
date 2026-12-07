package com.lucky.common.agent.execute;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.lucky.common.agent.tool.ToolConfigKeys;
import com.lucky.common.agent.tool.ToolDefinition;
import com.lucky.common.agent.tool.ToolResultLimits;
import com.lucky.common.agent.tool.ToolTimeouts;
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

import java.util.Map;

/**
 * HTTP 工具执行器
 * <p>
 * 把模型的调用参数转成一次 HTTP 请求：
 * GET/DELETE 拼到查询串，POST/PUT/PATCH 作为 JSON 请求体。
 * URL 与请求头支持 {@code ${参数名}} 占位符。
 *
 * @author lucky
 */
@Slf4j
public class HttpToolExecutor implements ToolExecutor {

    private static final String DEFAULT_METHOD = "POST";

    private final ToolDefinition tool;

    private final RestClient restClient;

    public HttpToolExecutor(ToolDefinition tool) {
        this.tool = tool;
        this.restClient = buildRestClient();
    }

    /**
     * 构建带超时的客户端
     * <p>
     * 默认的 RestClient.create() 没有超时，一旦上游不响应会永久阻塞，
     * 进而拖住整个智能体对话线程。
     */
    private static RestClient buildRestClient() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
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

        try {
            RestClient.RequestBodySpec spec = restClient.method(method).uri(url);
            JSONObject headers = config.getJSONObject(ToolConfigKeys.HEADERS);
            if (headers != null) {
                for (String key : headers.keySet()) {
                    spec.header(key, replace(headers.getStr(key), args));
                }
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
