package com.lucky.ai.capability.chat.chain.context;

import com.lucky.ai.capability.chat.ChatRequest;
import com.lucky.ai.capability.chat.stream.ChatStreamSession;
import com.lucky.ai.domain.*;
import com.lucky.common.ai.param.ChatOptionsParam;
import dev.langchain4j.data.message.ChatMessage;
import lombok.Data;

import java.util.List;

/**
 * 流式聊天责任链上下文
 *
 * @author lucky
 */
@Data
public class ChatStreamContext {

    /**
     * 原始聊天请求参数
     */
    private final ChatRequest request;

    /**
     * 流会话：处理器经此向流实时推送事件
     */
    private final ChatStreamSession session;

    /**
     * 对话信息（对话校验处理器写入）
     */
    private AiChatConversation conversation;

    /**
     * 会话角色信息（角色校验处理器写入，未配置角色时为 null）
     */
    private AiChatRole chatRole;

    /**
     * 模型信息（模型校验处理器写入）
     */
    private AiModel model;

    /**
     * 模型密钥信息（apikey 校验处理器写入）
     */
    private AiApiKey apiKey;

    /**
     * 消息列表（消息构建处理器写入：系统消息 → 历史消息 → 用户消息）
     */
    private List<ChatMessage> messages;

    /**
     * 用户消息（消息持久化处理器写入）
     */
    private AiChatMessage userMessage;

    /**
     * 助手占位消息（消息持久化处理器写入）
     */
    private AiChatMessage assistantMessage;

    /**
     * 聊天选项参数（选项参数构建处理器装配，责任链产物，供大模型调用构建 ChatOptions）
     */
    private ChatOptionsParam chatOptionsParam;

}
