package com.lucky.common.ai.provider.chat;

import com.lucky.common.ai.param.ChatOptionsParam;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequestParameters;

/**
 * 聊天提供商接口（策略）
 *
 * @author lucky
 */
public interface ChatProvider {

    /**
     * 构建流式聊天模型
     *
     * @param baseUrl 基础Url
     * @param apiKey  apiKey
     * @return 流式聊天模型
     */
    StreamingChatModel buildStreamingChatModel(String baseUrl, String apiKey);

    /**
     * 构建聊天请求参数
     *
     * @param chatOptionsParam 聊天选项参数
     * @return 聊天请求参数
     */
    ChatRequestParameters buildChatOptions(ChatOptionsParam chatOptionsParam);

    /**
     * 获取提供商名称
     *
     * @return 提供商名称
     */
    String getProviderName();

}
