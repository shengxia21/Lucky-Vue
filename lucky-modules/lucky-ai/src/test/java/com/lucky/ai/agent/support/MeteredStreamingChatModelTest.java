package com.lucky.ai.agent.support;

import com.lucky.ai.support.AiUserContext;
import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiCallContextHolder;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.spi.AiCallGuard;
import com.lucky.common.core.exception.ServiceException;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.StreamingChatResponseHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 智能体链路的调用前校验
 * <p>
 * AiServices 由框架自行驱动模型实例，不经过网关的 chat/stream，
 * 因此配额校验必须由这个包装层在每轮调用前补上，否则智能体场景完全不受配额约束。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class MeteredStreamingChatModelTest {

    private static final ModelConfig CONFIG = new ModelConfig(
        1L, 2L, "openai", "https://api.example.com/v1", "sk-test", "gpt-4o-mini",
        null, null, Duration.ofSeconds(30), false);

    @Mock
    private ChatModelFactory factory;

    @AfterEach
    void clearContext() {
        AiUserContext.clear();
        AiCallContextHolder.clear();
    }

    @Test
    @DisplayName("配额校验不通过时不发起模型调用，异常交由 onError 上抛")
    void stopsBeforeDelegateWhenGuardRejects() {
        ServiceException denied = new ServiceException("Token 配额已用完（用户 / 主体 9）");
        StreamingChatModel delegate = mock(StreamingChatModel.class);
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        AiCallContextHolder.set(AiCallContext.of("trace-1", "chat", 9L, 3L));

        MeteredStreamingChatModel model = new MeteredStreamingChatModel(delegate, CONFIG, gatewayOf(context -> {
            throw denied;
        }));
        model.doChat(request(), handler);

        verify(delegate, never()).doChat(any(), any());
        ArgumentCaptor<Throwable> captor = ArgumentCaptor.forClass(Throwable.class);
        verify(handler).onError(captor.capture());
        assertThat(captor.getValue()).isSameAs(denied);
    }

    @Test
    @DisplayName("未绑定调用上下文时用用户快照补齐，校验不会因上下文缺失被跳过")
    void fallsBackToUserContextWhenCallContextMissing() {
        StreamingChatModel delegate = mock(StreamingChatModel.class);
        StreamingChatResponseHandler handler = mock(StreamingChatResponseHandler.class);
        AiUserContext.set(new AiUserContext(7L, 4L, false, Set.of(), Set.of()));
        AtomicReference<AiCallContext> seen = new AtomicReference<>();

        MeteredStreamingChatModel model = new MeteredStreamingChatModel(delegate, CONFIG, gatewayOf(seen::set));
        model.doChat(request(), handler);

        assertThat(seen.get()).isNotNull();
        assertThat(seen.get().userId()).isEqualTo(7L);
        assertThat(seen.get().deptId()).isEqualTo(4L);
        verify(delegate).doChat(any(), any());
    }

    private static ChatRequest request() {
        return ChatRequest.builder().messages(UserMessage.from("订单 A1001 到哪了")).build();
    }

    private AiGateway gatewayOf(AiCallGuard guard) {
        return new AiGateway(factory, List.of(), List.of(guard));
    }

}
