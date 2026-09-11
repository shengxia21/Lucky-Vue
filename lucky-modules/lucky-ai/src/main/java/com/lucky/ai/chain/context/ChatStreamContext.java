package com.lucky.ai.chain.context;

import com.lucky.ai.domain.AiApiKey;
import com.lucky.ai.domain.AiChatConversation;
import com.lucky.ai.domain.AiChatRole;
import com.lucky.ai.domain.AiModel;
import com.lucky.ai.domain.query.chat.ChatQuery;
import com.lucky.common.ai.domain.request.ChatRequest;
import com.lucky.common.core.utils.JsonUtils;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Sinks;

import java.util.List;

/**
 * 流式聊天责任链上下文
 *
 * @author lucky
 */
@Slf4j
@Data
public class ChatStreamContext {

    /**
     * 原始聊天请求参数
     */
    private final ChatQuery query;

    /**
     * 事件流（unicast 单订阅者：订阅前推送的事件先缓冲、订阅后回放）
     */
    private final Sinks.Many<ServerSentEvent<String>> eventSink = Sinks.many().unicast().onBackpressureBuffer();

    /**
     * 对话信息（对话校验处理器写入）
     */
    private AiChatConversation conversation;

    /**
     * 会话角色信息（角色校验处理器写入，未配置角色时为空对象）
     */
    private AiChatRole role;

    /**
     * 模型信息（模型校验处理器写入）
     */
    private AiModel model;

    /**
     * 模型密钥信息（apikey 校验处理器写入）
     */
    private AiApiKey apiKey;

    /**
     * 消息列表（消息构建处理器写入：系统消息 → 用户消息）
     */
    private List<Message> messages;

    /**
     * 聊天请求（聊天请求构建处理器装配，责任链产物，供 LLM 调用）
     */
    private ChatRequest chatRequest;

    /**
     * 向流实时发送自定义事件
     *
     * @param eventName 事件类型（与前端约定，如 search、notice）
     * @param data      事件数据
     */
    public void sendEvent(String eventName, Object data) {
        ServerSentEvent<String> event = ServerSentEvent.<String>builder()
                .event(eventName)
                .data(JsonUtils.toJSONString(data))
                .build();
        sendEvent(event);
    }

    /**
     * 向流实时发送事件
     *
     * @param event SSE 事件
     */
    public void sendEvent(ServerSentEvent<String> event) {
        // tryEmitNext 即时发射：链执行期间事件实时流向前端
        Sinks.EmitResult emitResult = eventSink.tryEmitNext(event);
        // 客户端已断开或流已终结时推送失败：仅记录日志，不影响责任链继续执行
        if (emitResult.isFailure()) {
            log.warn("流事件推送失败[{}]: event={}", emitResult, event.event());
        }
    }

}
