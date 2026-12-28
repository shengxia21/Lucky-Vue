package com.lucky.common.rag.config;

import com.lucky.common.rag.parse.DocumentParser;
import com.lucky.common.rag.parse.TextSplitter;
import com.lucky.common.rag.spi.EmbeddingProvider;
import com.lucky.common.rag.retrieve.RagRetriever;
import com.lucky.common.rag.storage.DocumentStorage;
import com.lucky.common.rag.storage.local.LocalDocumentStorage;
import com.lucky.common.vector.spi.VectorStore;
import com.lucky.common.vector.config.VectorAutoConfiguration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * RAG 内核自动装配
 * <p>
 * 解析、分片、本地存储三件是纯技术能力，引入即生效；
 * {@link RagRetriever} 需要向量库与向量化实现，缺一项时不注册，知识库页面自行降级。
 * <p>
 * 必须在 {@link VectorAutoConfiguration} 之后装配：{@code @ConditionalOnBean(VectorStore.class)}
 * 依赖向量库的 Bean 定义已经存在，顺序反了会让检索器静默缺失。
 *
 * @author lucky
 */
@AutoConfiguration(after = VectorAutoConfiguration.class)
@EnableConfigurationProperties(RagProperties.class)
public class RagAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public DocumentParser documentParser() {
        return new DocumentParser();
    }

    @Bean
    @ConditionalOnMissingBean
    public TextSplitter textSplitter() {
        return new TextSplitter();
    }

    @Bean
    @ConditionalOnMissingBean(DocumentStorage.class)
    public DocumentStorage documentStorage(RagProperties properties) {
        return new LocalDocumentStorage(properties.getUploadDir());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(VectorStore.class)
    public RagRetriever ragRetriever(VectorStore vectorStore, ObjectProvider<EmbeddingProvider> embeddingProvider) {
        return new RagRetriever(vectorStore, embeddingProvider);
    }

}
