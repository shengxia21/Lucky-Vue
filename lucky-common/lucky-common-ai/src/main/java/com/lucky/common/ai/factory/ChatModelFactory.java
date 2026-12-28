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
import java.util.function.BiFunction;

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
        OpenAiChatModel.OpenAiChatModelBuilder builder = applyConnection(OpenAiChatModel.builder(), config,
            OpenAiChatModel.OpenAiChatModelBuilder::baseUrl,
            OpenAiChatModel.OpenAiChatModelBuilder::apiKey,
            OpenAiChatModel.OpenAiChatModelBuilder::modelName,
            OpenAiChatModel.OpenAiChatModelBuilder::timeout,
            OpenAiChatModel.OpenAiChatModelBuilder::logRequests);
        if (config.temperature() != null) {
            builder.temperature(config.temperature());
        }
        if (config.maxTokens() != null) {
            builder.maxTokens(config.maxTokens());
        }
        return builder.build();
    }

    private StreamingChatModel buildStreaming(ModelConfig config) {
        OpenAiStreamingChatModel.OpenAiStreamingChatModelBuilder builder = applyConnection(
            OpenAiStreamingChatModel.builder(), config,
            OpenAiStreamingChatModel.OpenAiStreamingChatModelBuilder::baseUrl,
            OpenAiStreamingChatModel.OpenAiStreamingChatModelBuilder::apiKey,
            OpenAiStreamingChatModel.OpenAiStreamingChatModelBuilder::modelName,
            OpenAiStreamingChatModel.OpenAiStreamingChatModelBuilder::timeout,
            OpenAiStreamingChatModel.OpenAiStreamingChatModelBuilder::logRequests);
        if (config.temperature() != null) {
            builder.temperature(config.temperature());
        }
        if (config.maxTokens() != null) {
            builder.maxTokens(config.maxTokens());
        }
        return builder.build();
    }

    private EmbeddingModel buildEmbedding(ModelConfig config) {
        OpenAiEmbeddingModel.OpenAiEmbeddingModelBuilder builder = applyConnection(
            OpenAiEmbeddingModel.builder(), config,
            OpenAiEmbeddingModel.OpenAiEmbeddingModelBuilder::baseUrl,
            OpenAiEmbeddingModel.OpenAiEmbeddingModelBuilder::apiKey,
            OpenAiEmbeddingModel.OpenAiEmbeddingModelBuilder::modelName,
            OpenAiEmbeddingModel.OpenAiEmbeddingModelBuilder::timeout,
            OpenAiEmbeddingModel.OpenAiEmbeddingModelBuilder::logRequests);
        return builder.build();
    }

    /**
     * 应用三类模型构建器共有的连接配置（地址、密钥、模型名、超时与请求日志）
     * <p>
     * 三类构建器没有公共父接口，用设置器方法引用注入同一套连接配置，避免三处各写一遍。
     */
    private <B> B applyConnection(B builder, ModelConfig config,
                                  BiFunction<B, String, B> baseUrlSetter,
                                  BiFunction<B, String, B> apiKeySetter,
                                  BiFunction<B, String, B> modelNameSetter,
                                  BiFunction<B, Duration, B> timeoutSetter,
                                  BiFunction<B, Boolean, B> logRequestsSetter) {
        B result = baseUrlSetter.apply(builder, config.baseUrl());
        result = apiKeySetter.apply(result, config.apiKey());
        result = modelNameSetter.apply(result, config.modelKey());
        result = timeoutSetter.apply(result, resolveTimeout(config));
        return logRequestsSetter.apply(result, resolveLogRequests(config));
    }

    /**
     * 请求日志开关：模型配置显式开启或全局配置开启时生效，与超时同样支持回退全局配置
     */
    private boolean resolveLogRequests(ModelConfig config) {
        return config.logRequests() || properties.isLogRequests();
    }

    private Duration resolveTimeout(ModelConfig config) {
        return config.timeout() != null ? config.timeout() : properties.getTimeout();
    }

}
