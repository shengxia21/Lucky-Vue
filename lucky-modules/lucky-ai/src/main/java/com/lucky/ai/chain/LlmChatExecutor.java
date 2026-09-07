package com.lucky.ai.chain;

import com.lucky.ai.chain.context.ChatStreamContext;
import com.lucky.common.ai.domain.request.ChatRequest;
import com.lucky.common.ai.llm.chat.service.ChatService;
import com.lucky.common.security.utils.SecurityUtils;
import jakarta.annotation.Resource;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

/**
 * LLM 大模型调用执行器
 *
 * @author lucky
 */
@Component
public class LlmChatExecutor {

    @Resource
    private ChatService chatService;

    /**
     * 调用 LLM 大模型流式聊天
     *
     * @param context 责任链上下文
     * @return 结果流（SSE 事件流）
     */
    public Flux<ServerSentEvent<String>> chat(ChatStreamContext context) {
        // 构建聊天请求
        ChatRequest chatRequest = ChatRequest.builder()
                .enableThinking(context.getQuery().getEnableThinking())
                .enableSearch(context.getQuery().getEnableSearch())
                .attachmentUrls(context.getQuery().getAttachmentUrls())
                .conversationId(context.getConversation().getId())
                .historyMessageCount(context.getConversation().getHistoryMessageCount())
                .persona(context.getRole().getPersona())
                .provider(context.getModel().getProvider())
                .model(context.getModel().getModel())
                .apiKey(context.getApiKey().getApiKey())
                .url(context.getApiKey().getUrl())
                .messages(context.getMessages())
                .userId(SecurityUtils.getUserId())
                .userName(SecurityUtils.getUserName())
                .deptId(SecurityUtils.getDeptId())
                .build();
        // 返回流式聊天结果流
        return chatService.chat(chatRequest);
    }

}
