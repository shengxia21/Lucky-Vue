package com.lucky.common.ai.sse.event;

import com.lucky.common.ai.domain.ChatMessageMetadata;
import org.springframework.ai.chat.messages.MessageType;

import java.time.LocalDateTime;

/**
 * 消息更新事件负载（event=update-message）
 *
 * @param role             消息角色（user / assistant）
 * @param id               消息编号（雪花 id 转字符串）
 * @param replyId          回复消息编号
 * @param provider         提供商
 * @param model            模型标志
 * @param promptTokens     提示词 Token 数量（用户消息为 null）
 * @param completionTokens 生成 Token 数量（用户消息为 null）
 * @param totalTokens      总 Token 数量（用户消息为 null）
 * @param createTime       创建时间
 * @author lucky
 */
public record UpdateMessageEvent(
        String role,
        String id,
        String replyId,
        String provider,
        String model,
        Integer promptTokens,
        Integer completionTokens,
        Integer totalTokens,
        LocalDateTime createTime
) {

    /**
     * 依据消息元数据与消息类型构造事件负载
     *
     * @param role     消息类型
     * @param metadata 消息元数据
     * @return 消息更新事件负载
     */
    public static UpdateMessageEvent from(MessageType role, ChatMessageMetadata metadata) {
        return new UpdateMessageEvent(
                role.getValue(),
                metadata.getId(),
                metadata.getReplyId(),
                metadata.getProvider(),
                metadata.getModel(),
                metadata.getPromptTokens(),
                metadata.getCompletionTokens(),
                metadata.getTotalTokens(),
                metadata.getCreateTime()
        );
    }

}
