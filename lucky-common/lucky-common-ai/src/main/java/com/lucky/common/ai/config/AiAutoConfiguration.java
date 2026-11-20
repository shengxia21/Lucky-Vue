package com.lucky.common.ai.config;

import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.spi.AiCallGuard;
import com.lucky.common.ai.spi.AiUsageSink;
import org.springframework.beans.factory.ObjectProvider;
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

    @Bean
    @ConditionalOnMissingBean
    public AiGateway aiGateway(ChatModelFactory factory, ObjectProvider<AiUsageSink> sinks,
                               ObjectProvider<AiCallGuard> guards) {
        return new AiGateway(factory, sinks.orderedStream().toList(), guards.orderedStream().toList());
    }

}
