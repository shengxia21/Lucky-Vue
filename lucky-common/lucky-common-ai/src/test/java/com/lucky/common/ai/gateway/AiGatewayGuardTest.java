package com.lucky.common.ai.gateway;

import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.ChatResult;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.spi.AiCallGuard;
import com.lucky.common.core.exception.ServiceException;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 网关调用前校验覆盖范围
 * <p>
 * 配额挂在 {@link AiCallGuard} 上，它是否被执行决定了「超限能不能拦住」。
 * 这里锁定 chat 与 embedding 两条入口：守卫拒绝时不得发起任何模型调用。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiGatewayGuardTest {

    private static final AiCallContext CONTEXT = AiCallContext.of("trace-1", "chat", 9L, 3L);

    private static final AiCallGuard DENIED = context -> {
        throw new ServiceException("Token 配额已用完");
    };

    @Mock
    private ChatModelFactory factory;

    @Test
    @DisplayName("会话前校验拒绝时，chat 不发起模型调用")
    void chatStopsWhenGuardRejects() {
        AiGateway gateway = new AiGateway(factory, List.of(), List.of(DENIED));

        assertThatThrownBy(() -> gateway.chat(List.of(config()), List.of(UserMessage.from("你好")), CONTEXT))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("配额");
        verify(factory, never()).chat(any());
    }

    @Test
    @DisplayName("向量化同样要过校验，拒绝时不构建模型实例")
    void embeddingStopsWhenGuardRejects() {
        AiGateway gateway = new AiGateway(factory, List.of(), List.of(DENIED));

        assertThatThrownBy(() -> gateway.embedding(config(), List.of("待向量化文本"), 10, CONTEXT))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("配额");
        verify(factory, never()).embedding(any());
    }

    @Test
    @DisplayName("校验通过后正常发起调用")
    void chatProceedsWhenGuardPasses() {
        ChatModel model = mock(ChatModel.class);
        when(model.chat(any(ChatRequest.class)))
            .thenReturn(ChatResponse.builder().aiMessage(AiMessage.from("ok")).build());
        when(factory.chat(any())).thenReturn(model);
        AiGateway gateway = new AiGateway(factory, List.of(), List.of(context -> {
        }));

        ChatResult result = gateway.chat(List.of(config()), List.of(UserMessage.from("你好")), CONTEXT);

        assertThat(result.text()).isEqualTo("ok");
    }

    private static ModelConfig config() {
        return new ModelConfig(1L, 2L, "openai", "https://api.example.com/v1", "sk-test",
            "gpt-4o-mini", null, null, Duration.ofSeconds(30), false);
    }

}
