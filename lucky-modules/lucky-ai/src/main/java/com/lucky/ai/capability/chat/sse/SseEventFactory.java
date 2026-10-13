package com.lucky.ai.capability.chat.sse;

import com.lucky.ai.capability.chat.sse.enums.SseEventType;
import com.lucky.ai.capability.chat.sse.event.*;
import com.lucky.common.core.utils.JsonUtils;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.http.codec.ServerSentEvent;

import java.time.LocalDateTime;

/**
 * AI 流式响应 SSE 事件工厂
 *
 * <ul>
 *   <li>thinking：{@code { "delta": "..." }} —— 思考内容增量</li>
 *   <li>text：{@code { "delta": "..." }} —— 正文内容增量</li>
 *   <li>error：{@code { "message": "..." }} —— 错误消息</li>
 *   <li>done：{@code { "reason": "stop" }} —— 流结束</li>
 *   <li>update-conversation：{@code { "id": "...", "updateTime": "..." }} —— 对话更新（前端据此更新对话时间分组）</li>
 *   <li>update-message：{@code { "role": "user"|"assistant", "id": "...", "createTime": "...", ... }} —— 消息更新（前端据此就地补齐占位消息）</li>
 * </ul>
 *
 * @author lucky
 */
public final class SseEventFactory {

    private SseEventFactory() {
    }

    /**
     * 构造思考内容 SSE 事件（event=thinking, data={ "delta": "..." }）
     *
     * @param delta 思考内容增量
     * @return thinking SSE 事件
     */
    public static ServerSentEvent<String> thinkingEvent(String delta) {
        return dataEvent(SseEventType.THINKING, JsonUtils.toJSONString(new ContentEvent(delta)));
    }

    /**
     * 构造正文内容 SSE 事件（event=text, data={ "delta": "..." }）
     *
     * @param delta 正文内容增量
     * @return text SSE 事件
     */
    public static ServerSentEvent<String> textEvent(String delta) {
        return dataEvent(SseEventType.TEXT, JsonUtils.toJSONString(new ContentEvent(delta)));
    }

    /**
     * 构造错误 SSE 事件（event=error, data={ "message": "..." }）
     *
     * @param errorMessage 异常信息
     * @return 错误 SSE 事件
     */
    public static ServerSentEvent<String> errorEvent(String errorMessage) {
        return dataEvent(SseEventType.ERROR, JsonUtils.toJSONString(new ErrorEvent(errorMessage)));
    }

    /**
     * 构造流结束 SSE 事件（event=done, data={ "reason": "stop" }）
     *
     * @return done SSE 事件
     */
    public static ServerSentEvent<String> doneEvent() {
        return dataEvent(SseEventType.DONE, JsonUtils.toJSONString(new DoneEvent("stop")));
    }

    /**
     * 构造对话更新 SSE 事件（event=update-conversation, data={ "id": "...", "updateTime": "..." }）
     *
     * @param id         对话编号
     * @param updateTime 更新时间
     * @return update-conversation SSE 事件
     */
    public static ServerSentEvent<String> updateConversationEvent(Long id, LocalDateTime updateTime) {
        // 对话编号 Long → String：与全局 Jackson 的 Long → String 序列化行为对齐，规避雪花 id 超出 JS 安全整数范围
        return dataEvent(SseEventType.UPDATE_CONVERSATION, JsonUtils.toJSONString(new UpdateConversationEvent(String.valueOf(id), updateTime)));
    }

    /**
     * 构造用户消息更新 SSE 事件（event=update-message，仅携带用户消息所需的编号与创建时间）
     *
     * @param id         用户消息编号
     * @param createTime 用户消息创建时间
     * @return update-message SSE 事件（编号为 null 时返回 null，调用方跳过推送）
     */
    public static ServerSentEvent<String> updateUserMessageEvent(Long id, LocalDateTime createTime) {
        if (id == null) {
            return null;
        }
        return dataEvent(SseEventType.UPDATE_MESSAGE, JsonUtils.toJSONString(new UserMessageUpdatedEvent(MessageType.USER.getValue(), String.valueOf(id), createTime)));
    }

    /**
     * 构造助手消息更新 SSE 事件（event=update-message，仅携带终态补齐所需字段）
     *
     * @param id               助手消息编号（为 null 时返回 null，调用方跳过推送）
     * @param replyId          回复的用户消息编号
     * @param provider         提供商
     * @param model            模型标志
     * @param flowStatus       消息流终态
     * @param errorMessage     失败原因（仅失败时有值）
     * @param promptTokens     提示词 Token 数量
     * @param completionTokens 生成 Token 数量
     * @param totalTokens      总 Token 数量
     * @param createTime       占位消息创建时间（前端与完成时间配合计算生成耗时）
     * @param finishTime       生成完成时间
     * @return update-message SSE 事件
     */
    public static ServerSentEvent<String> updateAssistantMessageEvent(Long id, Long replyId, String provider, String model,
                                                                      String flowStatus, String errorMessage, Integer promptTokens,
                                                                      Integer completionTokens, Integer totalTokens,
                                                                      LocalDateTime createTime, LocalDateTime finishTime) {
        if (id == null) {
            return null;
        }
        return updateMessageEvent(new AssistantMessageUpdatedEvent(
                MessageType.ASSISTANT.getValue(),
                String.valueOf(id),
                replyId == null ? null : String.valueOf(replyId),
                provider,
                model,
                flowStatus,
                promptTokens,
                completionTokens,
                totalTokens,
                errorMessage,
                createTime,
                finishTime));
    }

    /**
     * 构造消息更新 SSE 事件（event=update-message，负载由调用方构建）
     * <p>用户消息与助手消息的负载结构不同，此处只负责事件封装</p>
     *
     * @param payload 消息更新负载（为 null 时返回 null，调用方跳过推送）
     * @return update-message SSE 事件
     */
    public static ServerSentEvent<String> updateMessageEvent(Object payload) {
        if (payload == null) {
            return null;
        }
        return dataEvent(SseEventType.UPDATE_MESSAGE, JsonUtils.toJSONString(payload));
    }

    /**
     * 构造数据 SSE 事件
     *
     * @param type 事件类型
     * @param data 事件负载（JSON 字符串）
     * @return SSE 事件
     */
    private static ServerSentEvent<String> dataEvent(SseEventType type, String data) {
        return ServerSentEvent.<String>builder()
                .event(type.getValue())
                .data(data)
                .build();
    }

}
