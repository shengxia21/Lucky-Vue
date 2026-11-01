package com.lucky.common.ai.config;

import com.lucky.common.ai.factory.ChatModelFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * AI 能力自动装配
 * <p>
 * 引入 lucky-common-ai 即生效，可通过 {@code lucky.ai.enabled=false} 关闭。
 * <p>
 *
 * @author lucky
 */
@AutoConfiguration
@EnableConfigurationProperties(AiProperties.class)
@ConditionalOnProperty(prefix = "lucky.ai", name = "enabled", havingValue = "true", matchIfMissing = true)
public class AiAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public ChatModelFactory chatModelFactory(AiProperties properties) {
        return new ChatModelFactory(properties);
    }

}
