package com.lucky.common.ai.config;

import com.lucky.common.ai.factory.ChatProviderFactory;
import com.lucky.common.ai.factory.ImageProviderFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Spring Ai 配置类
 *
 * @author lucky
 */
@AutoConfiguration
public class SpringAiConfiguration {

    @Bean
    ChatProviderFactory chatProviderFactory() {
        return new ChatProviderFactory();
    }

    @Bean
    ImageProviderFactory imageProviderFactory() {
        return new ImageProviderFactory();
    }

}
