package com.lucky.common.ai.provider.chat.impl;

import com.lucky.common.ai.enums.Provider;
import com.lucky.common.ai.param.ChatOptionsParam;
import com.lucky.common.ai.provider.chat.ChatProvider;
import dev.langchain4j.community.model.dashscope.QwenChatRequestParameters;
import dev.langchain4j.community.model.dashscope.QwenStreamingChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequestParameters;
import org.springframework.stereotype.Component;

/**
 * 通义千问策略
 *
 * @author lucky
 */
@Component
public class TongYiProviderImpl implements ChatProvider {

    @Override
    public StreamingChatModel buildStreamingChatModel(String baseUrl, String apiKey) {
        // baseUrl 空白时 SDK 自动回退默认基址 https://dashscope.aliyuncs.com/api/v1
        return QwenStreamingChatModel.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .build();
    }

    @Override
    public ChatRequestParameters buildChatOptions(ChatOptionsParam chatOptionsParam) {
        QwenChatRequestParameters.Builder builder = QwenChatRequestParameters.builder()
                .modelName(chatOptionsParam.getModel())
                .enableThinking(chatOptionsParam.getEnableThinking())
                .enableSearch(chatOptionsParam.getEnableSearch());
        // 仅显式开启时强制多模态；未开启时保持 null，由 SDK 按模型名（-vl-/-omni- 等）自动判定
        if (Boolean.TRUE.equals(chatOptionsParam.getEnableMultimodal())) {
            builder.isMultimodalModel(true);
        }
        return builder.build();
    }

    @Override
    public String getProviderName() {
        return Provider.TONG_YI.getCode();
    }

}
