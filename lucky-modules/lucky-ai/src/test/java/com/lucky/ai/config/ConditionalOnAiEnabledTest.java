package com.lucky.ai.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 业务模块装配开关
 * <p>
 * 关闭 lucky.ai 时 lucky-ai 的 Bean 不参与装配，避免依赖缺失的内核 Bean 导致应用启动失败。
 *
 * @author lucky
 */
class ConditionalOnAiEnabledTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
        .withUserConfiguration(SampleConfig.class);

    @Test
    @DisplayName("默认开启：未配置 lucky.ai.enabled 时 Bean 正常注册")
    void registersByDefault() {
        contextRunner.run(context -> assertThat(context).hasSingleBean(SampleBean.class));
    }

    @Test
    @DisplayName("显式开启：lucky.ai.enabled=true 时 Bean 正常注册")
    void registersWhenEnabled() {
        contextRunner.withPropertyValues("lucky.ai.enabled=true")
            .run(context -> assertThat(context).hasSingleBean(SampleBean.class));
    }

    @Test
    @DisplayName("关闭 AI：lucky.ai.enabled=false 时 Bean 不注册且上下文启动成功")
    void skipsWhenDisabled() {
        contextRunner.withPropertyValues("lucky.ai.enabled=false").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(SampleBean.class);
        });
    }

    @Configuration
    static class SampleConfig {

        @Bean
        @ConditionalOnAiEnabled
        SampleBean sampleBean() {
            return new SampleBean();
        }

    }

    static class SampleBean {

    }

}
