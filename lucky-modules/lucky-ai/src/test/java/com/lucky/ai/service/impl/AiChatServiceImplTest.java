package com.lucky.ai.service.impl;

import com.lucky.ai.domain.AiModel;
import com.lucky.ai.domain.bo.AiChatMessageBo;
import com.lucky.ai.domain.bo.AiChatBo;
import com.lucky.ai.domain.vo.AiModelTestVo;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.grant.ResourceGrantChecker;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.model.AiModelResolver;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.ChatResult;
import com.lucky.common.ai.model.EmbeddingResult;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.runtime.ChatExecution;
import com.lucky.common.core.exception.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 模型连通性测试
 * <p>
 * 关键约束：向量模型必须走 /embeddings，对话模型必须走 /chat/completions。
 * 两者协议不同，混用会直接报「model_not_supported」。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiChatServiceImplTest {

    @Mock
    private AiModelResolver modelResolver;
    @Mock
    private AiGateway aiGateway;
    @Mock
    private AiModelMapper modelMapper;
    @Mock
    private ResourceGrantChecker resourceGrantChecker;

    @InjectMocks
    private AiChatServiceImpl chatService;

    private static ModelConfig config() {
        return new ModelConfig(1L, 2L, "openai", "https://api.example.com/v1", "sk-test", "text-embedding-3", null, null, null, false);
    }

    @Test
    @DisplayName("向量模型连通测试走 embedding 接口，并回带实际维度与配置维度")
    void testEmbeddingModel() {
        AiModel model = new AiModel();
        model.setModelId(1L);
        model.setModelType("embedding");
        model.setDimension(1024);
        when(modelMapper.selectById(1L)).thenReturn(model);
        when(modelResolver.buildConfig(1L)).thenReturn(config());
        when(aiGateway.embedding(any(), anyList(), anyInt(), any()))
            .thenReturn(new EmbeddingResult(List.of(new float[1536]), 12, 88L));

        AiModelTestVo vo = chatService.test(1L, "连通性测试");

        assertThat(vo.getVectorDimension()).isEqualTo(1536);
        assertThat(vo.getExpectedDimension()).isEqualTo(1024);
        assertThat(vo.getLatencyMs()).isEqualTo(88L);
        verify(aiGateway, never()).chat(any(), anyList(), any());
    }

    @Test
    @DisplayName("对话模型连通测试仍走 chat 接口，不触发向量化")
    void testChatModel() {
        AiModel model = new AiModel();
        model.setModelId(1L);
        model.setModelType("chat");
        when(modelMapper.selectById(1L)).thenReturn(model);
        when(modelResolver.buildConfig(1L)).thenReturn(config());
        when(aiGateway.chat(any(), anyList(), any()))
            .thenReturn(new ChatResult("你好", 5, 3, 120L, "STOP"));

        AiModelTestVo vo = chatService.test(1L, "你好");

        assertThat(vo.getContent()).isEqualTo("你好");
        assertThat(vo.getCompletionTokens()).isEqualTo(3);
        assertThat(vo.getVectorDimension()).isNull();
        verify(aiGateway, never()).embedding(any(), anyList(), anyInt(), any());
    }

    @Test
    @DisplayName("连通测试：模型未获资源授权时拒绝，不发起模型调用也不再回查模型")
    void testRejectsUnauthorizedModel() {
        when(modelResolver.buildConfig(1L)).thenReturn(config());
        doThrow(new ServiceException("当前账号未被授权使用该模型"))
            .when(resourceGrantChecker).assertAccess(ResourceGrantType.MODEL, 1L, "text-embedding-3");

        assertThatThrownBy(() -> chatService.test(1L, "连通性测试"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("未被授权");

        verify(aiGateway, never()).chat(any(), anyList(), any());
        verify(aiGateway, never()).embedding(any(), anyList(), anyInt(), any());
        verify(modelMapper, never()).selectById(any());
    }

    @Test
    @DisplayName("通用对话：SSE 超时触发取消句柄，执行不再继续")
    void streamTimeoutCancelsExecution() {
        when(modelResolver.resolveChain(any())).thenReturn(List.of(config()));
        AtomicReference<Runnable> timeoutCallback = new AtomicReference<>();
        AtomicReference<ChatExecution> executionRef = new AtomicReference<>();
        try (MockedConstruction<SseEmitter> mocked = mockConstruction(SseEmitter.class, (emitter, context) ->
            doAnswer(inv -> {
                timeoutCallback.set(inv.getArgument(0));
                return null;
            }).when(emitter).onTimeout(any(Runnable.class)))) {
            doStream(inv -> {
                ChatExecution execution = inv.getArgument(6);
                executionRef.set(execution);
                timeoutCallback.get().run();
            });

            SseEmitter emitter = chatService.stream(chatRequest());
            assertThat(mocked.constructed()).containsExactly(emitter);
            verify(emitter).complete();
        }
        assertThat(executionRef.get()).isNotNull();
        assertThat(executionRef.get().isCancelled()).isTrue();
    }

    @Test
    @DisplayName("通用对话：SSE 推送失败（客户端断开）立即取消执行")
    void streamSendFailureCancelsExecution() {
        when(modelResolver.resolveChain(any())).thenReturn(List.of(config()));
        AtomicReference<ChatExecution> executionRef = new AtomicReference<>();
        try (MockedConstruction<SseEmitter> mocked = mockConstruction(SseEmitter.class, (emitter, context) -> {
            try {
                doThrow(new IOException("broken pipe")).when(emitter).send(any(SseEmitter.SseEventBuilder.class));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        })) {
            doStream(inv -> {
                executionRef.set(inv.getArgument(6));
                Consumer<String> onToken = inv.getArgument(3);
                onToken.accept("增量内容");
            });

            chatService.stream(chatRequest());
            assertThat(executionRef.get()).isNotNull();
            assertThat(executionRef.get().isCancelled()).isTrue();
        }
    }

    @Test
    @DisplayName("通用对话：连接异常（客户端中止）立即取消执行")
    void streamClientErrorCancelsExecution() {
        when(modelResolver.resolveChain(any())).thenReturn(List.of(config()));
        AtomicReference<Consumer<Throwable>> errorCallback = new AtomicReference<>();
        AtomicReference<ChatExecution> executionRef = new AtomicReference<>();
        try (MockedConstruction<SseEmitter> mocked = mockConstruction(SseEmitter.class, (emitter, context) ->
            doAnswer(inv -> {
                errorCallback.set(inv.getArgument(0));
                return null;
            }).when(emitter).onError(any()))) {
            doStream(inv -> {
                executionRef.set(inv.getArgument(6));
                errorCallback.get().accept(new IOException("client aborted"));
            });

            chatService.stream(chatRequest());
            assertThat(executionRef.get()).isNotNull();
            assertThat(executionRef.get().isCancelled()).isTrue();
        }
    }

    @Test
    @DisplayName("通用对话：执行异常没有 message 时仍下发 error 事件并结束连接")
    void streamErrorWithoutMessageStillSendsErrorEvent() throws Exception {
        when(modelResolver.resolveChain(any())).thenReturn(List.of(config()));
        ArgumentCaptor<SseEmitter.SseEventBuilder> events = ArgumentCaptor.forClass(SseEmitter.SseEventBuilder.class);
        try (MockedConstruction<SseEmitter> mocked = mockConstruction(SseEmitter.class)) {
            doStream(inv -> {
                Consumer<Throwable> onError = inv.getArgument(5);
                onError.accept(new IllegalStateException((String) null));
            });

            SseEmitter emitter = chatService.stream(chatRequest());
            verify(emitter, atLeastOnce()).send(events.capture());
            assertThat(events.getAllValues()).anyMatch(builder -> eventContains(builder, "error", "执行失败"));
            verify(emitter).complete();
        }
    }

    private static boolean eventContains(SseEmitter.SseEventBuilder builder, String eventName, String message) {
        List<Object> parts = builder.build().stream()
            .map(ResponseBodyEmitter.DataWithMediaType::getData)
            .toList();
        boolean hasEvent = parts.stream()
            .filter(CharSequence.class::isInstance)
            .map(Object::toString)
            .anyMatch(text -> text.contains("event:" + eventName));
        boolean hasMessage = parts.stream()
            .anyMatch(part -> part instanceof Map<?, ?> map && message.equals(map.get("message")));
        return hasEvent && hasMessage;
    }

    private void doStream(Consumer<InvocationOnMock> scenario) {
        doAnswer(invocation -> {
            scenario.accept(invocation);
            return null;
        }).when(aiGateway).stream(anyList(), anyList(), any(), any(), any(), any(), any());
    }

    private static AiChatBo chatRequest() {
        AiChatMessageBo message = new AiChatMessageBo();
        message.setRole("user");
        message.setContent("你好");
        AiChatBo request = new AiChatBo();
        request.setMessages(List.of(message));
        return request;
    }

}
