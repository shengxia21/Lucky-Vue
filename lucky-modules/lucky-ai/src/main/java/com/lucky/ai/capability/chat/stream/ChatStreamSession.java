package com.lucky.ai.capability.chat.stream;

import com.lucky.ai.capability.chat.sse.SseEventFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

import java.time.LocalDateTime;

/**
 * 聊天流会话
 *
 * @author lucky
 */
@Slf4j
public class ChatStreamSession {

    /**
     * 事件流（unicast 单订阅者：订阅前推送的事件先缓冲、订阅后回放）
     */
    private final Sinks.Many<ServerSentEvent<String>> sink = Sinks.many().unicast().onBackpressureBuffer();

    /**
     * 发射事件
     *
     * @param event SSE 事件（为 null 时跳过）
     */
    private void emit(ServerSentEvent<String> event) {
        if (event == null) {
            return;
        }
        Sinks.EmitResult emitResult = this.sink.tryEmitNext(event);
        // 推送失败仅记录日志
        if (emitResult.isFailure()) {
            log.warn("流事件推送失败[{}]", emitResult);
        }
    }

    /**
     * 推送思考内容增量（event=thinking）
     *
     * @param delta 思考内容增量
     */
    public void emitThinking(String delta) {
        this.emit(SseEventFactory.thinkingEvent(delta));
    }

    /**
     * 推送正文内容增量（event=text）
     *
     * @param delta 正文内容增量
     */
    public void emitText(String delta) {
        this.emit(SseEventFactory.textEvent(delta));
    }

    /**
     * 推送用户消息更新事件（event=update-message，前端据此就地补齐占位气泡与发送时间）
     *
     * @param id         用户消息编号
     * @param createTime 用户消息创建时间
     */
    public void emitUpdateUserMessage(Long id, LocalDateTime createTime) {
        this.emit(SseEventFactory.updateUserMessageEvent(id, createTime));
    }

    /**
     * 推送助手消息终态更新事件（event=update-message，终结回填后调用）
     *
     * @param id               助手消息编号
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
     */
    public void emitUpdateAssistantMessage(Long id, Long replyId, String provider, String model, String flowStatus,
                                           String errorMessage, Integer promptTokens, Integer completionTokens,
                                           Integer totalTokens, LocalDateTime createTime, LocalDateTime finishTime) {
        this.emit(SseEventFactory.updateAssistantMessageEvent(id, replyId, provider, model, flowStatus,
                errorMessage, promptTokens, completionTokens, totalTokens, createTime, finishTime));
    }

    /**
     * 推送对话更新事件（event=update-conversation，前端据此更新对话时间分组）
     *
     * @param id         对话编号
     * @param updateTime 更新时间
     */
    public void emitUpdateConversation(Long id, LocalDateTime updateTime) {
        this.emit(SseEventFactory.updateConversationEvent(id, updateTime));
    }

    /**
     * 推送错误事件（event=error）
     *
     * @param message 错误信息
     */
    public void emitError(String message) {
        this.emit(SseEventFactory.errorEvent(message));
    }

    /**
     * 推送流结束事件（event=done）
     */
    public void emitDone() {
        this.emit(SseEventFactory.doneEvent());
    }

    /**
     * 事件流（应先于出口流订阅，保证处理器中途推送的事件不漏）
     *
     * @return SSE 事件流
     */
    public Flux<ServerSentEvent<String>> eventStream() {
        return this.sink.asFlux();
    }

    /**
     * 终结事件流（出口流终结时调用，保证 merge 整体完成）
     */
    public void complete() {
        this.sink.tryEmitComplete();
    }

}
