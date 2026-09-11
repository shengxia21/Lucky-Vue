package com.lucky.common.ai.chat.emitter;

import com.lucky.common.ai.domain.ChatMessageMetadata;
import com.lucky.common.ai.sse.SseEventFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/**
 * 消息更新事件发射器（请求作用域）
 *
 * @author lucky
 */
@Slf4j
public class UpdateMessageEventEmitter {

    private final Sinks.Many<ServerSentEvent<String>> sink = Sinks.many().unicast().onBackpressureBuffer();

    /**
     * 消息落库完成回调
     *
     * @param role      消息角色（user / assistant）
     * @param metadata 消息元数据（为 null 时跳过推送）
     */
    public void onMessageSaved(MessageType role, ChatMessageMetadata metadata) {
        this.emit(role, SseEventFactory.updateMessageEvent(role, metadata));
    }

    /**
     * 更新事件流（应先于 LLM 流订阅，保证 t0 事件不漏）
     *
     * @return 更新 SSE 事件流
     */
    public Flux<ServerSentEvent<String>> asFlux() {
        return this.sink.asFlux();
    }

    /**
     * 终结更新事件流（出口流终结时调用，保证 merge 整体完成）
     */
    public void complete() {
        this.sink.tryEmitComplete();
    }

    /**
     * 推送消息更新事件
     *
     * @param role  消息类型（仅用于日志）
     * @param event 更新事件（元信息为 null 时工厂返回 null，直接跳过）
     */
    private void emit(MessageType role, ServerSentEvent<String> event) {
        if (event == null) {
            return;
        }
        Sinks.EmitResult emitResult = this.sink.tryEmitNext(event);
        // 客户端已断开或流已终结时推送失败：仅记录日志，不影响消息落库结果
        if (emitResult.isFailure()) {
            log.warn("消息更新事件推送失败[{}]: {}", role, emitResult);
        }
    }

}