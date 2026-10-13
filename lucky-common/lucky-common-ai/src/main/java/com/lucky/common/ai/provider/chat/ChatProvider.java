package com.lucky.common.ai.provider.chat;

import com.lucky.common.ai.param.ChatOptionsParam;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;

/**
 * 聊天提供商接口（策略）
 *
 * @author lucky
 */
public interface ChatProvider extends ResponseContentExtractor {

    /**
     * 构建聊天模型
     *
     * @param baseUrl 基础Url
     * @param apiKey  apiKey
     * @return 聊天模型
     */
    ChatModel buildChatModel(String baseUrl, String apiKey);

    /**
     * 构建聊天选项
     *
     * @param chatOptionsParam 聊天选项参数
     * @return 聊天选项
     */
    ChatOptions buildChatOptions(ChatOptionsParam chatOptionsParam);

    /**
     * 获取提供商名称
     *
     * @return 提供商名称
     */
    String getProviderName();

}
