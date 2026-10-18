package com.lucky.ai.capability.chat.chain.handler.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjUtil;
import cn.hutool.core.util.StrUtil;
import com.lucky.ai.capability.chat.chain.context.ChatStreamContext;
import com.lucky.ai.capability.chat.chain.handler.ChatStreamHandler;
import com.lucky.ai.domain.AiChatMessage;
import com.lucky.common.ai.chat.memory.ChatMemoryStore;
import com.lucky.common.ai.chat.memory.ChatMemoryStore.ChatMemoryRound;
import com.lucky.common.ai.enums.MessageType;
import com.lucky.common.core.enums.YesNo;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.data.message.*;
import jakarta.annotation.Resource;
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
        List<ChatMessage> messages = new ArrayList<>();
        // 添加系统消息（聊天角色，未配置角色时跳过）
        if (ObjUtil.isNotNull(context.getChatRole()) && StrUtil.isNotBlank(context.getChatRole().getPersona())) {
            messages.add(SystemMessage.from(context.getChatRole().getPersona()));
        }
        // 添加历史消息（存储层按轮返回完整对话，直接展平）
        messages.addAll(this.loadHistory(context));
        // 添加当前用户消息（多模态模型才携带附件，避免向纯文本模型发送图片内容）
        messages.add(this.buildUserMessage(
                context.getRequest().getContent(),
                context.getRequest().getAttachmentUrls(),
                this.isMultimodal(context)));
        // 写入上下文供后续处理器使用
        context.setMessages(messages);
    }

    /**
     * 加载历史消息：存储层按"轮"返回完整对话（用户消息 + 有内容的助手回复），此处按序展平即可
     *
     * @param context 责任链上下文
     * @return 历史消息列表
     */
    private List<ChatMessage> loadHistory(ChatStreamContext context) {
        Integer historyRoundCount = context.getConversation().getHistoryMessageCount();
        if (historyRoundCount == null || historyRoundCount <= 0) {
            return List.of();
        }
        // 携带历史消息数按轮计，一轮 = 用户消息 + 助手消息
        List<ChatMemoryRound<AiChatMessage>> recentRounds = this.chatMemoryStore.findRecentRounds(
                context.getConversation().getId(), historyRoundCount);
        boolean multimodal = this.isMultimodal(context);
        return recentRounds.stream()
                .flatMap(round -> Stream.of(round.userMessage(), round.assistantMessage()))
                .map(message -> this.convertMessage(message, multimodal))
                .toList();
    }

    /**
     * 转换消息（聊天消息实体 → LangChain4j 消息）
     *
     * @param message    聊天消息实体
     * @param multimodal 当前模型是否支持多模态（决定历史用户消息是否携带附件）
     * @return LangChain4j 消息
     */
    private ChatMessage convertMessage(AiChatMessage message, boolean multimodal) {
        if (MessageType.USER.getValue().equals(message.getType())) {
            return this.buildUserMessage(message.getContent(), message.getAttachmentUrls(), multimodal);
        }
        if (MessageType.ASSISTANT.getValue().equals(message.getType())) {
            return this.buildAiMessage(message.getContent(), message.getReasoningContent());
        }
        if (MessageType.SYSTEM.getValue().equals(message.getType())) {
            return SystemMessage.from(StrUtil.nullToEmpty(message.getContent()));
        }
        if (MessageType.TOOL.getValue().equals(message.getType())) {
            // 当前表结构没有 toolCallId / toolName 列，无法构造合法的 ToolExecutionResultMessage
            throw new UnsupportedOperationException("暂不支持 tool 消息（缺少 toolCallId/toolName 映射）：" + message.getContent());
        }
        throw new IllegalArgumentException(StringUtils.format("未知消息类型({})", message.getType()));
    }

    /**
     * 构建用户消息：正文 + 多模态附件（图片）
     *
     * @param content       用户消息正文
     * @param attachmentUrls 附件 URL 列表
     * @param multimodal    模型是否支持多模态
     * @return 用户消息
     */
    private UserMessage buildUserMessage(String content, List<String> attachmentUrls, boolean multimodal) {
        List<Content> contents = new ArrayList<>();
        if (StrUtil.isNotBlank(content)) {
            contents.add(TextContent.from(content));
        }
        if (multimodal && CollUtil.isNotEmpty(attachmentUrls)) {
            attachmentUrls.stream()
                    .filter(StrUtil::isNotBlank)
                    .map(ImageContent::from)
                    .forEach(contents::add);
        }
        // 空内容兜底：构造一个空文本消息，避免 builder 无内容时行为不确定
        if (contents.isEmpty()) {
            return UserMessage.from(StrUtil.nullToEmpty(content));
        }
        return UserMessage.builder().contents(contents).build();
    }

    /**
     * 构建助手消息：正文 + 思考内容
     *
     * @param content          助手消息正文
     * @param reasoningContent 思考内容
     * @return 助手消息
     */
    private AiMessage buildAiMessage(String content, String reasoningContent) {
        AiMessage.Builder builder = AiMessage.builder().text(StrUtil.nullToEmpty(content));
        if (StrUtil.isNotBlank(reasoningContent)) {
            builder.thinking(reasoningContent);
        }
        return builder.build();
    }

    /**
     * 当前模型是否支持多模态
     *
     * @param context 责任链上下文
     * @return true 表示支持多模态
     */
    private boolean isMultimodal(ChatStreamContext context) {
        return context.getModel() != null && YesNo.YES.getCode().equals(context.getModel().getEnableMultimodal());
    }

}
