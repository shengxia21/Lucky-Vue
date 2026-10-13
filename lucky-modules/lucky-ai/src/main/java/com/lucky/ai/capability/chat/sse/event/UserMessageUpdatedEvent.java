package com.lucky.ai.capability.chat.sse.event;

import java.time.LocalDateTime;

/**
 * 用户消息更新事件负载（event=update-message）
 *
 * @param role       消息角色（固定为 user）
 * @param id         消息编号（雪花 id 转字符串）
 * @param createTime 创建时间
 * @author lucky
 */
public record UserMessageUpdatedEvent(String role, String id, LocalDateTime createTime) {
}