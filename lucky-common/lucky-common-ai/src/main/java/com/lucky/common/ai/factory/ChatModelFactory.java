package com.lucky.common.ai.factory;

import com.lucky.common.ai.config.AiProperties;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;

/**
 * 对话模型构建工厂
 * <p>
 * 基于 OpenAI 兼容协议构建模型实例。DeepSeek、通义千问、智谱等厂商均提供兼容接口，
 * 只需替换 baseUrl 与 modelName 即可接入。
 * <p>
 *
 * @author lucky
 */
public class ChatModelFactory {

    private final AiProperties properties;

    public ChatModelFactory(AiProperties properties) {
        this.properties = properties;
    }

    /**
     * 构建对话模型实例
     *
     * @param baseUrl   厂商接口地址，如 https://api.deepseek.com/v1
     * @param apiKey    访问密钥
     * @param modelName 模型标识，如 deepseek-chat
     * @return 对话模型
     */
    public ChatModel create(String baseUrl, String apiKey, String modelName) {
        return OpenAiChatModel.builder()
            .baseUrl(baseUrl)
            .apiKey(apiKey)
            .modelName(modelName)
            .timeout(properties.getTimeout())
            .logRequests(properties.isLogRequests())
            .build();
    }

}
