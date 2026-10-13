package com.lucky.ai.capability.chat.chain.handler.impl;

import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.StrUtil;
import com.lucky.ai.capability.chat.chain.context.ChatStreamContext;
import com.lucky.ai.capability.chat.chain.handler.ChatStreamHandler;
import com.lucky.ai.domain.AiChatMessage;
import com.lucky.common.ai.chat.memory.ChatMemoryStore;
import com.lucky.common.ai.chat.memory.ChatMemoryStore.ChatMemoryRound;
import com.lucky.common.core.utils.StringUtils;
import jakarta.annotation.Resource;
import org.springframework.ai.chat.messages.*;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * 消息构建处理器
 *
 * @author lucky
 */
@Component
@Order(100)
public class MessageBuildHandler implements ChatStreamHandler {

    @Resource
    private ChatMemoryStore<AiChatMessage> chatMemoryStore;

    @Override
    public String getName() {
        return "消息构建处理器";
    }

    @Override
    public void handle(ChatStreamContext context) {
        List<Message> messages = new ArrayList<>();
        // 添加系统消息（聊天角色，未配置角色时跳过）
        if (ObjUtil.isNotNull(context.getChatRole()) && StrUtil.isNotBlank(context.getChatRole().getPersona())) {
            messages.add(new SystemMessage(context.getChatRole().getPersona()));
        }
        // 添加历史消息（存储层按轮返回完整对话，直接展平）
        messages.addAll(this.loadHistory(context));
        // 添加当前用户消息
        messages.add(new UserMessage(context.getRequest().getContent()));
        // 写入上下文供后续处理器使用
        context.setMessages(messages);
    }

    /**
     * 加载历史消息：存储层按"轮"返回完整对话（用户消息 + 有内容的助手回复），此处按序展平即可
     *
     * @param context 责任链上下文
     * @return 历史消息列表
     */
    private List<Message> loadHistory(ChatStreamContext context) {
        Integer historyRoundCount = context.getConversation().getHistoryMessageCount();
        if (historyRoundCount == null || historyRoundCount <= 0) {
            return List.of();
        }
        // 携带历史消息数按轮计，一轮 = 用户消息 + 助手消息
        List<ChatMemoryRound<AiChatMessage>> recentRounds = this.chatMemoryStore.findRecentRounds(
                context.getConversation().getId(), historyRoundCount);
        return recentRounds.stream()
                .flatMap(round -> Stream.of(round.userMessage(), round.assistantMessage()))
                .map(this::convertMessage)
                .toList();
    }

    /**
     * 转换消息（聊天消息实体 → Spring AI 消息）
     *
     * @param message 聊天消息实体
     * @return Spring AI 消息
     */
    private Message convertMessage(AiChatMessage message) {
        if (MessageType.USER.getValue().equals(message.getType())) {
            return new UserMessage(message.getContent());
        }
        if (MessageType.ASSISTANT.getValue().equals(message.getType())) {
            return new AssistantMessage(message.getContent());
        }
        if (MessageType.SYSTEM.getValue().equals(message.getType())) {
            return new SystemMessage(message.getContent());
        }
        if (MessageType.TOOL.getValue().equals(message.getType())) {
            throw new UnsupportedOperationException("暂不支持 tool 消息：" + message.getContent());
        }
        throw new IllegalArgumentException(StringUtils.format("未知消息类型({})", message.getType()));
    }

}
