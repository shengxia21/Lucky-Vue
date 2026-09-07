package com.lucky.ai.chain.handler.impl;

import com.lucky.ai.chain.context.ChatStreamContext;
import com.lucky.ai.chain.handler.ChatStreamHandler;
import com.lucky.common.ai.domain.request.ChatRequest;
import com.lucky.common.security.utils.SecurityUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 聊天请求构建处理器（责任链末端）
 *
 * @author lucky
 */
@Component
@Order(200)
public class ChatRequestBuildHandler implements ChatStreamHandler {

    @Override
    public String getName() {
        return "聊天请求构建处理器";
    }

    @Override
    public void handle(ChatStreamContext context) {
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
        context.setChatRequest(chatRequest);
    }

}