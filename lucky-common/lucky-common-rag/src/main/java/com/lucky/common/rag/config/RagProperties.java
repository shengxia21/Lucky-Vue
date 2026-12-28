package com.lucky.common.rag.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * RAG 配置
 * <p>
 * 配置项前缀沿用 {@code lucky.ai.rag}，从业务模块下沉到内核后不需要改配置文件。
 *
 * @author lucky
 */
@Data
@ConfigurationProperties(prefix = "lucky.ai.rag")
public class RagProperties {

    /**
     * 原始文档存放目录
     * <p>
     * 本地磁盘实现便于重新解析；生产环境可替换为对象存储适配实现。
     */
    private String uploadDir = "./data/ai-docs";

}
