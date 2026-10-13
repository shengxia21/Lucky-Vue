package com.lucky.ai.capability.chat.sse.event;

import java.time.LocalDateTime;

/**
 * 助手消息更新事件负载（event=update-message）
 *
 * @param role             消息角色（固定为 assistant）
 * @param id               消息编号（雪花 id 转字符串）
 * @param replyId          回复的用户消息编号
 * @param provider         提供商
 * @param model            模型标志
 * @param flowStatus       消息流状态（streaming 生成中 / completed 已完成 / failed 已失败 / aborted 已中断）
 * @param promptTokens     提示词 Token 数量（用户消息为 null）
 * @param completionTokens 生成 Token 数量（用户消息为 null）
 * @param totalTokens      总 Token 数量（用户消息为 null）
 * @param errorMessage     失败原因（flow_status=failed 时有值）
 * @param createTime       创建时间
 * @param finishTime       生成完成时间
 * @author lucky
 */
public record AssistantMessageUpdatedEvent(
        String role,
        String id,
        String replyId,
        String provider,
        String model,
        String flowStatus,
        Integer promptTokens,
        Integer completionTokens,
        Integer totalTokens,
        String errorMessage,
        LocalDateTime createTime,
        LocalDateTime finishTime
) {

}
