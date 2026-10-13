package com.lucky.ai.capability.chat.chain.handler.impl;

import cn.hutool.core.util.ObjUtil;
import com.lucky.ai.capability.chat.chain.context.ChatStreamContext;
import com.lucky.ai.capability.chat.chain.handler.ChatStreamHandler;
import com.lucky.ai.domain.AiChatMessage;
import com.lucky.ai.enums.FlowStatus;
import com.lucky.common.ai.chat.memory.ChatMemoryStore;
import com.lucky.common.ai.chat.memory.ChatMemoryStore.ChatMemoryRound;
import com.lucky.common.security.utils.SecurityUtils;
import jakarta.annotation.Resource;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 消息持久化处理器
 *
 * @author lucky
 */
@Component
@Order(150)
public class MessagePersistHandler implements ChatStreamHandler {

    @Resource
    private ChatMemoryStore<AiChatMessage> chatMemoryStore;

    @Override
    public String getName() {
        return "消息持久化处理器";
    }

    @Override
    public void handle(ChatStreamContext context) {
        // 成对保存：用户消息插入即完成态，助手占位消息生成中状态（回复关系由存储库依据用户消息编号回填）
        ChatMemoryRound<AiChatMessage> savedRound = this.chatMemoryStore.save(this.buildUserMessage(context), this.buildAssistantPlaceholder(context));
        // 回填了编号与创建时间的消息写入上下文，供聊天选项参数构建与流水线终结回填使用
        context.setUserMessage(savedRound.userMessage());
        context.setAssistantMessage(savedRound.assistantMessage());
        // 下发用户消息更新事件（仅携带编号与创建时间），前端据此就地补齐占位气泡与发送时间（事件流先于出口流订阅，t0 事件不漏）
        context.getSession().emitUpdateUserMessage(savedRound.userMessage().getId(), savedRound.userMessage().getCreateTime());
    }

    /**
     * 构建用户消息
     *
     * @param context 责任链上下文
     * @return 用户消息实体
     */
    private AiChatMessage buildUserMessage(ChatStreamContext context) {
        AiChatMessage userMessage = new AiChatMessage();
        userMessage.setUserId(SecurityUtils.getUserId());
        userMessage.setConversationId(context.getConversation().getId());
        userMessage.setProvider(context.getModel().getProvider());
        userMessage.setModel(context.getModel().getModel());
        userMessage.setType(MessageType.USER.getValue());
        userMessage.setContent(context.getRequest().getContent());
        userMessage.setAttachmentUrls(context.getRequest().getAttachmentUrls());
        return userMessage;
    }

    /**
     * 构建助手占位消息（回复编号无需预先设置，由存储实现回填）
     *
     * @param context 责任链上下文
     * @return 助手占位消息实体
     */
    private AiChatMessage buildAssistantPlaceholder(ChatStreamContext context) {
        AiChatMessage assistantMessage = new AiChatMessage();
        assistantMessage.setUserId(SecurityUtils.getUserId());
        assistantMessage.setConversationId(context.getConversation().getId());
        assistantMessage.setProvider(context.getModel().getProvider());
        assistantMessage.setModel(context.getModel().getModel());
        assistantMessage.setType(MessageType.ASSISTANT.getValue());
        assistantMessage.setSystemMessage(ObjUtil.isNull(context.getChatRole()) ? null : context.getChatRole().getPersona());
        assistantMessage.setFlowStatus(FlowStatus.STREAMING.getValue());
        return assistantMessage;
    }

}
