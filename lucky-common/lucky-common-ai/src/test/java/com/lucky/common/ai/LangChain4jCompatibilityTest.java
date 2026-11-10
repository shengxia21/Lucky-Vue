package com.lucky.common.ai;

import com.lucky.common.ai.config.AiAutoConfiguration;
import com.lucky.common.ai.config.AiProperties;
import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.ModelConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 技术栈兼容性验证
 * <p>
 * 验证 LangChain4j 1.23.0 能否在 Spring Boot 4.1.1 + JDK 21 环境下正常装配与构建模型实例。
 * <p>
 * 本测试不发起真实网络请求，可在无 API Key 的 CI 环境执行。
 * 真实厂商连通性验证见 {@link AiProviderLiveTest}。
 *
 * @author lucky
 */
class LangChain4jCompatibilityTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AiAutoConfiguration.class));

    private ModelConfig sampleConfig() {
        return new ModelConfig(
            1L, 1L, "deepseek", "https://api.deepseek.com/v1", "sk-placeholder", "deepseek-flash",
            0.7, 1024, Duration.ofSeconds(30), false
        );
    }

    @Test
    @DisplayName("自动装配应注册模型工厂、网关与配置")
    void shouldRegisterBeans() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(ChatModelFactory.class);
            assertThat(context).hasSingleBean(AiGateway.class);
            assertThat(context).hasSingleBean(AiProperties.class);
        });
    }

    @Test
    @DisplayName("应能构建 OpenAI 兼容的对话模型实例")
    void shouldBuildChatModel() {
        runner.run(context -> {
            ChatModelFactory factory = context.getBean(ChatModelFactory.class);
            assertThat(factory.chat(sampleConfig())).isNotNull();
            assertThat(factory.streaming(sampleConfig())).isNotNull();
        });
    }

    @Test
    @DisplayName("相同配置应命中缓存，不重复构建实例")
    void shouldCacheModelInstance() {
        runner.run(context -> {
            ChatModelFactory factory = context.getBean(ChatModelFactory.class);

            Object chatFirst = factory.chat(sampleConfig());
            Object chatSecond = factory.chat(sampleConfig());
            assertThat(chatFirst).isSameAs(chatSecond);

            Object streamFirst = factory.streaming(sampleConfig());
            Object streamSecond = factory.streaming(sampleConfig());
            assertThat(streamFirst).isSameAs(streamSecond);

            assertThat(factory.size()).isEqualTo(2);
        });
    }

    @Test
    @DisplayName("关闭开关后不应装配")
    void shouldNotLoadWhenDisabled() {
        runner.withPropertyValues("lucky.ai.enabled=false")
            .run(context -> assertThat(context).doesNotHaveBean(ChatModelFactory.class));
    }

}
