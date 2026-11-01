package com.lucky.common.ai.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * AI 能力配置
 *
 * @author lucky
 */
@Data
@ConfigurationProperties(prefix = "lucky.ai")
public class AiProperties {

    /**
     * 是否启用 AI 能力
     */
    private boolean enabled = true;

    /**
     * 模型请求超时时间
     */
    private Duration timeout = Duration.ofSeconds(60);

    /**
     * 是否记录模型请求与响应日志，生产环境请关闭
     */
    private boolean logRequests = false;

}
