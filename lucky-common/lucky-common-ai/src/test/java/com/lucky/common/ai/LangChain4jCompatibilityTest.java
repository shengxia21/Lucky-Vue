package com.lucky.common.ai;

import com.lucky.common.ai.config.AiAutoConfiguration;
import com.lucky.common.ai.config.AiProperties;
import com.lucky.common.ai.factory.ChatModelFactory;
import dev.langchain4j.model.chat.ChatModel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 技术栈兼容性验证
 * <p>
 * 验证 LangChain4j 1.23.0 能否在 Spring Boot 4.1.1 + JDK 21 环境下正常装配与构建模型实例。
 * <p>
 * 本测试不发起真实网络请求，可在无 API Key 的 CI 环境执行。
 *
 * @author lucky
 */
class LangChain4jCompatibilityTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(AiAutoConfiguration.class));

    @Test
    @DisplayName("自动装配应注册模型工厂与配置")
    void shouldRegisterChatModelFactory() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(ChatModelFactory.class);
            assertThat(context).hasSingleBean(AiProperties.class);
        });
    }

    @Test
    @DisplayName("应能构建 OpenAI 兼容的对话模型实例")
    void shouldBuildChatModel() {
        runner.run(context -> {
            ChatModelFactory factory = context.getBean(ChatModelFactory.class);
            ChatModel model = factory.create(
                "https://api.deepseek.com/v1",
                "sk-placeholder",
                "deepseek-chat"
            );
            assertThat(model).isNotNull();
        });
    }

    @Test
    @DisplayName("关闭开关后不应装配")
    void shouldNotLoadWhenDisabled() {
        runner.withPropertyValues("lucky.ai.enabled=false")
            .run(context -> assertThat(context).doesNotHaveBean(ChatModelFactory.class));
    }

}
