package com.lucky.common.ai.provider.chat.impl;

import com.lucky.common.ai.enums.Provider;
import com.lucky.common.ai.param.ChatOptionsParam;
import com.lucky.common.ai.provider.chat.ChatProvider;
import com.lucky.common.core.utils.StringUtils;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.zhipuai.ZhiPuAiAssistantMessage;
import org.springframework.ai.zhipuai.ZhiPuAiChatModel;
import org.springframework.ai.zhipuai.ZhiPuAiChatOptions;
import org.springframework.ai.zhipuai.api.ZhiPuAiApi;
import org.springframework.stereotype.Component;

/**
 * 智普策略
 *
 * @author lucky
 */
@Component
public class ZhiPuProviderImpl implements ChatProvider {

    @Override
    public ChatModel buildChatModel(String baseUrl, String apiKey) {
        ZhiPuAiApi.Builder builder = ZhiPuAiApi.builder().apiKey(apiKey);
        if (StringUtils.isNotBlank(baseUrl)) {
            builder.baseUrl(baseUrl);
        }
        ZhiPuAiApi zhiPuApi = builder.build();
        return new ZhiPuAiChatModel(zhiPuApi);
    }

    @Override
    public ChatOptions buildChatOptions(ChatOptionsParam chatOptionsParam) {
        return ZhiPuAiChatOptions.builder()
                .model(chatOptionsParam.getModel())
                .thinking(chatOptionsParam.getEnableThinking() ? ZhiPuAiApi.ChatCompletionRequest.Thinking.enabled() : ZhiPuAiApi.ChatCompletionRequest.Thinking.disabled())
                .build();
    }

    @Override
    public String extractReasoningContent(AssistantMessage assistantMessage) {
        return ((ZhiPuAiAssistantMessage) assistantMessage).getReasoningContent();
    }

    @Override
    public String getProviderName() {
        return Provider.ZHI_PU.getCode();
    }

}
