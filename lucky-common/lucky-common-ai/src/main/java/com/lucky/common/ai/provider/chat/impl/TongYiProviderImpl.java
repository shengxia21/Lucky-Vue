package com.lucky.common.ai.provider.chat.impl;

import com.alibaba.cloud.ai.dashscope.api.DashScopeApi;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatOptions;
import com.lucky.common.ai.enums.Provider;
import com.lucky.common.ai.param.ChatOptionsParam;
import com.lucky.common.ai.provider.chat.ChatProvider;
import com.lucky.common.core.utils.StringUtils;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.stereotype.Component;

/**
 * 通义千问策略
 *
 * @author lucky
 */
@Component
public class TongYiProviderImpl implements ChatProvider {

    @Override
    public ChatModel buildChatModel(String baseUrl, String apiKey) {
        DashScopeApi.Builder builder = DashScopeApi.builder().apiKey(apiKey);
        if (StringUtils.isNotBlank(baseUrl)) {
            builder.baseUrl(baseUrl);
        }
        DashScopeApi dashScopeApi = builder.build();
        return DashScopeChatModel.builder()
                .dashScopeApi(dashScopeApi)
                .build();
    }

    @Override
    public ChatOptions buildChatOptions(ChatOptionsParam chatOptionsParam) {
        return DashScopeChatOptions.builder()
                .model(chatOptionsParam.getModel())
                .enableThinking(chatOptionsParam.getEnableThinking())
                .enableSearch(chatOptionsParam.getEnableSearch())
                .build();
    }

    @Override
    public String extractReasoningContent(AssistantMessage assistantMessage) {
        return (String) assistantMessage.getMetadata().getOrDefault("reasoningContent", "");
    }

    @Override
    public String getProviderName() {
        return Provider.TONG_YI.getCode();
    }

}
