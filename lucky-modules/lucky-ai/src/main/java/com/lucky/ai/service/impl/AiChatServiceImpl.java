package com.lucky.ai.service.impl;

import cn.hutool.core.util.IdUtil;
import com.lucky.ai.domain.dto.AiChatMessage;
import com.lucky.ai.domain.dto.AiChatRequest;
import com.lucky.ai.service.AiModelResolver;
import com.lucky.ai.service.IAiChatService;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.core.exception.ServiceException;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * AI 对话服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class AiChatServiceImpl implements IAiChatService {

    private static final long SSE_TIMEOUT_MS = 5 * 60 * 1000L;

    private final AiModelResolver modelResolver;
    private final AiGateway aiGateway;

    @Override
    public SseEmitter stream(AiChatRequest request) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        String traceId = IdUtil.fastSimpleUUID();
        AiCallContext context = AiCallContext.of(traceId, request.getScene());

        List<ModelConfig> chain;
        try {
            chain = request.getModelId() != null
                ? List.of(requireModel(request.getModelId()))
                : modelResolver.resolveChain(request.getScene());
        } catch (Exception e) {
            sendEvent(emitter, "error", Map.of("message", e.getMessage()));
            emitter.complete();
            return emitter;
        }

        emitter.onTimeout(emitter::complete);
        emitter.onError(e -> log.warn("SSE 连接异常 traceId={}", traceId, e));

        List<ChatMessage> messages = toMessages(request.getMessages());
        aiGateway.stream(chain, messages, context,
            token -> sendEvent(emitter, "message", Map.of("content", token)),
            () -> {
                sendEvent(emitter, "done", Map.of("traceId", traceId));
                emitter.complete();
            },
            error -> {
                log.warn("对话失败 traceId={}", traceId, error);
                sendEvent(emitter, "error", Map.of("message", error.getMessage()));
                emitter.complete();
            });
        return emitter;
    }

    @Override
    public String test(Long modelId, String userMessage) {
        ModelConfig config = requireModel(modelId);
        return aiGateway.chat(
            List.of(config),
            List.of(UserMessage.from(userMessage)),
            AiCallContext.of(IdUtil.fastSimpleUUID(), "test")
        );
    }

    private ModelConfig requireModel(Long modelId) {
        ModelConfig config = modelResolver.buildConfig(modelId);
        if (config == null) {
            throw new ServiceException("模型不可用，请检查模型、厂商与密钥状态：" + modelId);
        }
        return config;
    }

    private List<ChatMessage> toMessages(List<AiChatMessage> source) {
        List<ChatMessage> messages = new ArrayList<>(source.size());
        for (AiChatMessage item : source) {
            String role = item.getRole() == null ? "user" : item.getRole().toLowerCase();
            String content = item.getContent() == null ? "" : item.getContent();
            switch (role) {
                case "system" -> messages.add(SystemMessage.from(content));
                case "assistant" -> messages.add(AiMessage.from(content));
                default -> messages.add(UserMessage.from(content));
            }
        }
        return messages;
    }

    private void sendEvent(SseEmitter emitter, String name, Object data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (Exception e) {
            log.debug("SSE 推送失败，客户端可能已断开：{}", name);
        }
    }

}
