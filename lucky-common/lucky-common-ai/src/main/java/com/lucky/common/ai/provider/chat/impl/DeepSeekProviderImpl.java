package com.lucky.common.ai.provider.chat.impl;

import com.lucky.common.ai.enums.Provider;
import com.lucky.common.ai.param.ChatOptionsParam;
import com.lucky.common.ai.provider.chat.ChatProvider;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import dev.langchain4j.model.openai.OpenAiChatRequestParameters;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * DeepSeek策略
 *
 * @author lucky
 */
@Component
public class DeepSeekProviderImpl implements ChatProvider {

    private static final String DEFAULT_BASE_URL = "https://api.deepseek.com";

    @Override
    public StreamingChatModel buildStreamingChatModel(String baseUrl, String apiKey) {
        // 配置空白时兜底 DeepSeek 官方基址（不可沿用 OpenAI 默认域名）
        String resolvedBaseUrl = StringUtils.isNotBlank(baseUrl) ? baseUrl : DEFAULT_BASE_URL;
        return OpenAiStreamingChatModel.builder()
                .apiKey(apiKey)
                // 读取并透出思考内容（DeepSeek 思考模式的 reasoning_content → PartialThinking 事件）
                .returnThinking(true)
                .baseUrl(resolvedBaseUrl)
                .build();
    }

    @Override
    public ChatRequestParameters buildChatOptions(ChatOptionsParam chatOptionsParam) {
        OpenAiChatRequestParameters.Builder builder = OpenAiChatRequestParameters.builder()
                .modelName(chatOptionsParam.getModel());
        // 深度思考开关：{"thinking": {"type": "enabled/disabled"}}，官方 OpenAI 兼容格式的请求体顶层字段，
        // 经 customParameters 透传（@JsonAnyGetter 平铺进请求体）
        Boolean enableThinking = chatOptionsParam.getEnableThinking();
        if (enableThinking != null) {
            Map<String, Object> thinking = Map.of("thinking", Map.of("type", enableThinking ? "enabled" : "disabled"));
            builder.customParameters(thinking);
        }
        return builder.build();
    }

    @Override
    public String getProviderName() {
        return Provider.DEEP_SEEK.getCode();
    }

}
