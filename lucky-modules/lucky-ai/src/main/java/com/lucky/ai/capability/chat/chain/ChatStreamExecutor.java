package com.lucky.ai.capability.chat.chain;

import com.lucky.ai.capability.chat.ChatRequest;
import com.lucky.ai.capability.chat.ChatStreamOrchestrator;
import com.lucky.ai.capability.chat.chain.context.ChatStreamContext;
import com.lucky.ai.capability.chat.chain.handler.ChatStreamHandler;
import com.lucky.ai.capability.chat.stream.ChatStreamSession;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.List;

/**
 * 流式聊天执行器
 *
 * @author lucky
 */
@Slf4j
@Component
public class ChatStreamExecutor {

    @Resource
    private List<ChatStreamHandler> handlers;

    @Resource
    private ChatStreamOrchestrator chatStreamOrchestrator;

    /**
     * 流式聊天：调用大模型并把响应编排为 SSE 事件流
     *
     * @param query 聊天请求参数
     * @return SSE 事件流：处理器中途推送的实时事件 + 出口流
     */
    public Flux<ServerSentEvent<String>> chatStream(ChatRequest query) {
        // 流会话（按请求创建）：统一事件通道，承载责任链中途推送的事件与流终结事件
        ChatStreamSession session = new ChatStreamSession();
        ChatStreamContext context = new ChatStreamContext(query, session);
        // defer 到订阅时同步执行责任链：处理器中途推送的事件经会话缓冲回放、实时下发；
        // 事件流与模型响应流的合并由聊天流编排器完成；出口流终结时关闭会话事件流，保证 merge 整体完成
        return Flux.defer(() -> executeChain(context, session))
                .doFinally(signal -> session.complete());
    }

    /**
     * 同步执行责任链，返回出口流
     *
     * @param context 责任链上下文
     * @param session 流会话
     * @return 出口流：正常完成为聊天流编排器编排的 SSE 事件流；处理器异常为 error + done 事件
     */
    private Flux<ServerSentEvent<String>> executeChain(ChatStreamContext context, ChatStreamSession session) {
        // 处理器：校验与准备，任一异常即终止链路
        for (ChatStreamHandler handler : handlers) {
            try {
                handler.handle(context);
            } catch (Exception e) {
                log.error("责任链处理器[{}]执行异常: 原因={}", handler.getName(), e.getMessage());
                session.emitError(e.getMessage());
                session.emitDone();
                return session.eventStream();
            }
        }
        // 调用大模型：超时 / 聚合 / 终结回填 / SSE 事件转换等流相关操作均在聊天流编排器内完成
        return chatStreamOrchestrator.chat(context);
    }

}
