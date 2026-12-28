package com.lucky.ai.support;

import com.lucky.common.ai.event.SseEvents;
import com.lucky.common.ai.runtime.ChatExecution;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;

/**
 * SSE 事件推送
 * <p>
 * 对话、知识库问答与智能体三条链路原先各写一份推送与错误处理方法，口径逐渐分叉：
 * 有的对空异常说明做了兜底，有的没有，导致错误事件发不出去。这里统一收口：
 * 写失败基本只有一种原因——客户端已经断开，因此把推送失败当作断开信号立即取消执行，
 * 避免异常被吞掉后服务端继续消耗 Token；非 IO 异常（如载荷序列化失败）单独告警便于定位。
 *
 * @author lucky
 */
@Slf4j
public final class SseEventSender {

    private SseEventSender() {
    }

    /**
     * 推送 SSE 事件
     *
     * @param emitter   事件输出
     * @param name      事件名，取值见 {@link SseEvents}
     * @param data      事件载荷
     * @param execution 执行句柄，尚未开始执行的场景可传 null
     */
    public static void send(SseEmitter emitter, String name, Object data, ChatExecution execution) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (Exception e) {
            if (e instanceof IOException) {
                log.debug("SSE 推送失败，客户端可能已断开：{} reason={}", name, e.getMessage());
            } else {
                log.warn("SSE 推送失败，事件载荷可能无法序列化：{} reason={}", name, e.getMessage());
            }
            if (execution != null) {
                execution.cancel();
            }
        }
    }

    /**
     * 推送错误事件
     * <p>
     * 异常的 message 可能为空（如部分网络异常），而 {@code Map.of} 不接受 null 值，
     * 直接塞进去会抛 NPE 并被推送失败分支吞掉，前端将永远等不到 error 事件、只能停在生成中。
     *
     * @param emitter   事件输出
     * @param error     失败原因，可为空
     * @param execution 执行句柄，尚未开始执行的场景可传 null
     */
    public static void error(SseEmitter emitter, Throwable error, ChatExecution execution) {
        send(emitter, SseEvents.ERROR, Map.of("message", errorMessage(error)), execution);
    }

    /**
     * 提取可读的失败原因，缺失时回落到默认文案
     */
    public static String errorMessage(Throwable error) {
        if (error == null || error.getMessage() == null || error.getMessage().isBlank()) {
            return "执行失败";
        }
        return error.getMessage();
    }

}
