package com.lucky.ai.service.impl;

import cn.hutool.core.util.IdUtil;
import com.lucky.ai.constant.AiScenes;
import com.lucky.ai.constant.SseEvents;
import com.lucky.ai.domain.AiModel;
import com.lucky.ai.domain.dto.AiChatMessage;
import com.lucky.ai.domain.dto.AiChatRequest;
import com.lucky.ai.domain.vo.AiModelTestVo;
import com.lucky.ai.enums.AiModelType;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.support.AiModelResolver;
import com.lucky.ai.support.ResourceGrantChecker;
import com.lucky.ai.service.IAiChatService;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.ChatResult;
import com.lucky.common.ai.model.EmbeddingResult;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.satoken.utils.LoginHelper;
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

    /**
     * 向量模型探活文本，取短句，避免触发厂商长度限制
     */
    private static final String PROBE_TEXT = "连通性测试";

    private final AiModelResolver modelResolver;
    private final AiGateway aiGateway;
    private final AiModelMapper modelMapper;
    private final ResourceGrantChecker resourceGrantChecker;

    @Override
    public SseEmitter stream(AiChatRequest request) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        String traceId = IdUtil.fastSimpleUUID();
        // 登录态只在请求线程内有效，必须在这里取出后随上下文带入回调线程
        AiCallContext context = AiCallContext.of(traceId, request.getScene(), currentUserId(), currentDeptId());

        List<ModelConfig> chain;
        try {
            chain = request.getModelId() != null
                ? List.of(requireUsableModel(request.getModelId()))
                : modelResolver.resolveChain(request.getScene());
        } catch (Exception e) {
            sendEvent(emitter, SseEvents.ERROR, Map.of("message", e.getMessage()));
            emitter.complete();
            return emitter;
        }

        emitter.onTimeout(emitter::complete);
        emitter.onError(e -> log.warn("SSE 连接异常 traceId={}", traceId, e));

        List<ChatMessage> messages = toMessages(request.getMessages());
        aiGateway.stream(chain, messages, context,
            token -> sendEvent(emitter, SseEvents.MESSAGE, Map.of("content", token)),
            () -> {
                sendEvent(emitter, SseEvents.DONE, Map.of("traceId", traceId));
                emitter.complete();
            },
            error -> {
                log.warn("对话失败 traceId={}", traceId, error);
                sendEvent(emitter, SseEvents.ERROR, Map.of("message", error.getMessage()));
                emitter.complete();
            });
        return emitter;
    }

    @Override
    public AiModelTestVo test(Long modelId, String userMessage) {
        AiModel model = modelMapper.selectById(modelId);
        if (model == null) {
            throw new ServiceException("模型不存在：" + modelId);
        }
        ModelConfig config = requireModel(modelId);
        // 向量模型走 /embeddings，对话模型走 /chat/completions，两者协议不同不能互测
        if (AiModelType.EMBEDDING.is(model.getModelType())) {
            return testEmbedding(model, config);
        }
        ChatResult result = aiGateway.chat(
            List.of(config),
            List.of(UserMessage.from(userMessage)),
            AiCallContext.of(IdUtil.fastSimpleUUID(), AiScenes.TEST, currentUserId(), currentDeptId())
        );
        if (StringUtils.isBlank(result.text())) {
            log.warn("模型连通测试返回正文为空 model={} finishReason={} completionTokens={}",
                config.modelKey(), result.finishReason(), result.completionTokens());
        }
        AiModelTestVo vo = new AiModelTestVo();
        vo.setModelId(config.modelId());
        vo.setModelKey(config.modelKey());
        vo.setContent(result.text());
        vo.setPromptTokens(result.promptTokens());
        vo.setCompletionTokens(result.completionTokens());
        vo.setLatencyMs(result.latencyMs());
        vo.setFinishReason(result.finishReason());
        return vo;
    }

    /**
     * 向量模型连通性测试
     * <p>
     * 只验证「接口可达 + 密钥有效 + 模型存在」，并回带实际维度供前端与配置值比对。
     * 维度不一致时模型本身仍可用，但建库会失败，因此不在后端中断，交由前端提示。
     */
    private AiModelTestVo testEmbedding(AiModel model, ModelConfig config) {
        EmbeddingResult result = aiGateway.embedding(config, List.of(PROBE_TEXT), 1,
            AiCallContext.of(IdUtil.fastSimpleUUID(), AiScenes.TEST, currentUserId(), currentDeptId()));
        int dimension = result.vectors().isEmpty() ? 0 : result.vectors().get(0).length;
        if (dimension <= 0) {
            log.warn("向量模型连通测试未返回向量 model={}", config.modelKey());
        }
        AiModelTestVo vo = new AiModelTestVo();
        vo.setModelId(config.modelId());
        vo.setModelKey(config.modelKey());
        vo.setContent("");
        vo.setPromptTokens(result.promptTokens());
        vo.setCompletionTokens(0);
        vo.setLatencyMs(result.latencyMs());
        vo.setVectorDimension(dimension);
        vo.setExpectedDimension(model.getDimension());
        return vo;
    }

    /**
     * 读取当前登录用户，未登录或非 Web 线程时返回 null
     */
    private Long currentUserId() {
        try {
            return LoginHelper.isLogin() ? LoginHelper.getUserId() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 读取当前登录部门，未登录或非 Web 线程时返回 null
     */
    private Long currentDeptId() {
        try {
            return LoginHelper.isLogin() ? LoginHelper.getDeptId() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private ModelConfig requireModel(Long modelId) {
        ModelConfig config = modelResolver.buildConfig(modelId);
        if (config == null) {
            throw new ServiceException("模型不可用，请检查模型、厂商与密钥状态：" + modelId);
        }
        return config;
    }

    /**
     * 构建指定模型的配置，并校验资源授权
     * <p>
     * 显式传 modelId 是唯一能绕过场景路由直接用某个模型的入口，
     * 这里不校验的话，模型级授权就只是配置项，拦不住任何调用。
     */
    private ModelConfig requireUsableModel(Long modelId) {
        ModelConfig config = requireModel(modelId);
        resourceGrantChecker.assertAccess(ResourceGrantType.MODEL, config.modelId(), config.modelKey());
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
