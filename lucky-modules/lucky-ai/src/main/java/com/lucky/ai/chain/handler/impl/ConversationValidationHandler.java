package com.lucky.ai.chain.handler.impl;

import cn.hutool.core.util.ObjUtil;
import com.lucky.ai.chain.context.ChatStreamContext;
import com.lucky.ai.chain.handler.ChatStreamHandler;
import com.lucky.ai.domain.AiChatConversation;
import com.lucky.ai.service.IAiChatConversationService;
import com.lucky.common.ai.sse.SseEventFactory;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.security.utils.SecurityUtils;
import jakarta.annotation.Resource;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 对话校验处理器
 *
 * @author lucky
 */
@Component
@Order(1)
public class ConversationValidationHandler implements ChatStreamHandler {

    @Resource
    private IAiChatConversationService chatConversationService;

    @Override
    public String getName() {
        return "对话校验处理器";
    }

    @Override
    public void handle(ChatStreamContext context) {
        // 校验对话是否存在
        AiChatConversation conversation = chatConversationService.validateChatConversationExists(context.getQuery().getConversationId());
        // 校验对话是否属于当前用户
        if (ObjUtil.notEqual(conversation.getUserId(), SecurityUtils.getUserId())) {
            throw new ServiceException("对话不属于当前用户");
        }
        // 更新对话的更新时间（updateFill 无条件覆盖 updateTime，更新后实体即携带最新时间）
        chatConversationService.updateChatConversation(conversation);
        // 发送更新对话事件
        context.sendEvent(SseEventFactory.updateConversationEvent(conversation.getId(), conversation.getUpdateTime()));
        // 校验通过，写入上下文供后续处理器使用
        context.setConversation(conversation);
    }

}
