package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.hutool.core.util.IdUtil;
import com.lucky.ai.api.AiAssistService;
import com.lucky.ai.api.AiScenes;
import com.lucky.ai.api.domain.AiAssistCommand;
import com.lucky.ai.api.domain.AiAssistResult;
import com.lucky.ai.api.domain.AiAssistStreamListener;
import com.lucky.ai.support.AiModelResolver;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.ChatResult;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * AI 助手服务实现
 * <p>
 * 面向业务模块的最薄一层：把场景与消息翻译成模型降级链与调用上下文，
 * 实际调用统一走 {@link AiGateway}，因此计量、配额与降级行为与平台内其它链路完全一致。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Service
@RequiredArgsConstructor
public class AiAssistServiceImpl implements AiAssistService {

    private final AiModelResolver modelResolver;
    private final AiGateway aiGateway;

    @Override
    public AiAssistResult chat(AiAssistCommand command) {
        AiCallContext context = contextOf(command);
        List<ModelConfig> chain = modelResolver.resolveChain(context.scene());
        ChatResult result = aiGateway.chat(chain, messagesOf(command), context);
        return new AiAssistResult(
            context.traceId(),
            result.text(),
            result.promptTokens(),
            result.completionTokens(),
            result.latencyMs(),
            result.finishReason()
        );
    }

    @Override
    public String stream(AiAssistCommand command, AiAssistStreamListener listener) {
        if (listener == null) {
            throw new ServiceException("流式回调不能为空");
        }
        AiCallContext context = contextOf(command);
        List<ModelConfig> chain = modelResolver.resolveChain(context.scene());
        aiGateway.stream(chain, messagesOf(command), context,
            listener::onToken, listener::onComplete, listener::onError);
        return context.traceId();
    }

    @Override
    public boolean available() {
        try {
            return !modelResolver.resolveChain(AiScenes.CHAT).isEmpty();
        } catch (Exception e) {
            log.warn("AI 能力探测失败：{}", e.getMessage());
            return false;
        }
    }

    /**
     * 组装调用上下文：场景缺省为通用对话，traceId 缺省时新生成
     */
    private AiCallContext contextOf(AiAssistCommand command) {
        if (command == null || StringUtils.isBlank(command.message())) {
            throw new ServiceException("消息内容不能为空");
        }
        String scene = StringUtils.isBlank(command.scene()) ? AiScenes.CHAT : command.scene();
        String traceId = StringUtils.isBlank(command.traceId()) ? IdUtil.fastSimpleUUID() : command.traceId();
        return AiCallContext.of(traceId, scene, command.userId(), command.deptId());
    }

    /**
     * 组装消息：系统提示词可选，用户消息必填
     */
    private List<ChatMessage> messagesOf(AiAssistCommand command) {
        List<ChatMessage> messages = new ArrayList<>(2);
        if (StringUtils.isNotBlank(command.systemPrompt())) {
            messages.add(SystemMessage.from(command.systemPrompt()));
        }
        messages.add(UserMessage.from(command.message()));
        return messages;
    }

}
