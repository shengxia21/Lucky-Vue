package com.lucky.ai.capability.chat.sse.event;

import java.time.LocalDateTime;

/**
 * 对话更新事件负载（event=update-conversation）
 *
 * @param id         对话编号（雪花 id 转字符串）
 * @param updateTime 更新时间
 * @author lucky
 */
public record UpdateConversationEvent(
        String id,
        LocalDateTime updateTime
) {
}
