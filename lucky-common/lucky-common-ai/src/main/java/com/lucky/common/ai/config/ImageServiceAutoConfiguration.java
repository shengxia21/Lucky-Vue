package com.lucky.common.ai.config;

import com.lucky.common.ai.factory.ImageProviderFactory;
import com.lucky.common.ai.llm.image.service.ImageService;
import com.lucky.common.ai.llm.image.service.ResultStore;
import com.lucky.common.ai.llm.image.service.impl.DefaultImageService;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 图像服务自动配置类
 *
 * @author lucky
 */
@AutoConfiguration
@ConditionalOnClass(ImageService.class)
public class ImageServiceAutoConfiguration {

    @Bean
    ImageProviderFactory imageProviderFactory() {
        return new ImageProviderFactory();
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(ResultStore.class)
    ImageService imageService() {
        return new DefaultImageService();
    }

}
