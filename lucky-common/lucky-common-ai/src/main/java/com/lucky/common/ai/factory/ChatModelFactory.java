package com.lucky.common.ai.factory;

import com.lucky.common.ai.config.AiProperties;
import com.lucky.common.ai.model.ModelConfig;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 模型实例工厂
 * <p>
 * 按配置构建并缓存 LangChain4j 模型实例。模型实例持有 HTTP 连接与线程资源，
 * 不能每次请求重建，因此以「配置指纹」为键做缓存。
 * <p>
 * 配置变更后调用 {@link #evict(ModelConfig)} 精确失效，或 {@link #evictAll()} 全量失效。
 *
 * @author lucky
 */
public class ChatModelFactory {

    private final AiProperties properties;
    private final Map<String, ChatModel> chatCache = new ConcurrentHashMap<>();
    private final Map<String, StreamingChatModel> streamingCache = new ConcurrentHashMap<>();
    private final Map<String, EmbeddingModel> embeddingCache = new ConcurrentHashMap<>();

    public ChatModelFactory(AiProperties properties) {
        this.properties = properties;
    }

    /**
     * 获取（或构建）同步对话模型
     */
    public ChatModel chat(ModelConfig config) {
        return chatCache.computeIfAbsent(config.cacheKey(), key -> buildChat(config));
    }

    /**
     * 获取（或构建）流式对话模型
     */
    public StreamingChatModel streaming(ModelConfig config) {
        return streamingCache.computeIfAbsent(config.cacheKey(), key -> buildStreaming(config));
    }

    /**
     * 获取（或构建）向量模型
     */
    public EmbeddingModel embedding(ModelConfig config) {
        return embeddingCache.computeIfAbsent(config.cacheKey(), key -> buildEmbedding(config));
    }

    /**
     * 失效指定配置的实例
     */
    public void evict(ModelConfig config) {
        String key = config.cacheKey();
        chatCache.remove(key);
        streamingCache.remove(key);
        embeddingCache.remove(key);
    }

    /**
     * 清空全部实例
     */
    public void evictAll() {
        chatCache.clear();
        streamingCache.clear();
        embeddingCache.clear();
    }

    /**
     * 当前缓存的实例数量，用于监控
     */
    public int size() {
        return chatCache.size() + streamingCache.size() + embeddingCache.size();
    }

    private ChatModel buildChat(ModelConfig config) {
        var builder = OpenAiChatModel.builder()
            .baseUrl(config.baseUrl())
            .apiKey(config.apiKey())
            .modelName(config.modelKey())
            .timeout(resolveTimeout(config))
            .logRequests(config.logRequests());
        if (config.temperature() != null) {
            builder.temperature(config.temperature());
        }
        if (config.maxTokens() != null) {
            builder.maxTokens(config.maxTokens());
        }
        return builder.build();
    }

    private StreamingChatModel buildStreaming(ModelConfig config) {
        var builder = OpenAiStreamingChatModel.builder()
            .baseUrl(config.baseUrl())
            .apiKey(config.apiKey())
            .modelName(config.modelKey())
            .timeout(resolveTimeout(config))
            .logRequests(config.logRequests());
        if (config.temperature() != null) {
            builder.temperature(config.temperature());
        }
        if (config.maxTokens() != null) {
            builder.maxTokens(config.maxTokens());
        }
        return builder.build();
    }

    private EmbeddingModel buildEmbedding(ModelConfig config) {
        return OpenAiEmbeddingModel.builder()
            .baseUrl(config.baseUrl())
            .apiKey(config.apiKey())
            .modelName(config.modelKey())
            .timeout(resolveTimeout(config))
            .logRequests(config.logRequests())
            .build();
    }

    private Duration resolveTimeout(ModelConfig config) {
        return config.timeout() != null ? config.timeout() : properties.getTimeout();
    }

}
