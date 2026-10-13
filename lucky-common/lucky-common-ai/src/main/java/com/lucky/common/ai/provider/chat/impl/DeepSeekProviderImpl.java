package com.lucky.common.ai.provider.chat.impl;

import com.lucky.common.ai.enums.Provider;
import com.lucky.common.ai.param.ChatOptionsParam;
import com.lucky.common.ai.provider.chat.ChatProvider;
import com.lucky.common.core.utils.StringUtils;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.deepseek.DeepSeekAssistantMessage;
import org.springframework.ai.deepseek.DeepSeekChatModel;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.deepseek.api.DeepSeekApi;
import org.springframework.stereotype.Component;

/**
 * DeepSeek策略
 *
 * @author lucky
 */
@Component
public class DeepSeekProviderImpl implements ChatProvider {

    @Override
    public ChatModel buildChatModel(String baseUrl, String apiKey) {
        DeepSeekApi.Builder builder = DeepSeekApi.builder().apiKey(apiKey);
        if (StringUtils.isNotBlank(baseUrl)) {
            builder.baseUrl(baseUrl);
        }
        DeepSeekApi deepSeekApi = builder.build();
        return DeepSeekChatModel.builder()
                .deepSeekApi(deepSeekApi)
                .build();
    }

    @Override
    public ChatOptions buildChatOptions(ChatOptionsParam chatOptionsParam) {
        return DeepSeekChatOptions.builder()
                .model(chatOptionsParam.getModel())
                .build();
    }

    @Override
    public String extractReasoningContent(AssistantMessage assistantMessage) {
        return ((DeepSeekAssistantMessage) assistantMessage).getReasoningContent();
    }

    @Override
    public String getProviderName() {
        return Provider.DEEP_SEEK.getCode();
    }

}
