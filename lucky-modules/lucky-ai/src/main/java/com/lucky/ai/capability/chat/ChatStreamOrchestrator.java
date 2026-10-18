package com.lucky.ai.capability.chat;

import cn.hutool.core.util.StrUtil;
import com.lucky.ai.capability.chat.chain.context.ChatStreamContext;
import com.lucky.ai.capability.chat.stream.ChatStreamFinalizer;
import com.lucky.ai.capability.chat.stream.ChatStreamSession;
import com.lucky.ai.domain.AiApiKey;
import com.lucky.common.ai.factory.ChatProviderFactory;
import com.lucky.common.ai.provider.chat.ChatProvider;
import com.lucky.common.ai.utils.ChatModelCache;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatModelStreamingEvent;
import dev.langchain4j.model.chat.response.PartialResponse;
import dev.langchain4j.model.chat.response.PartialThinking;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.reactivestreams.FlowAdapters;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;

/**
 * 聊天流编排器：装配流式模型并编排流式响应
 *
 * @author lucky
 */
@Slf4j
@Component
public class ChatStreamOrchestrator {

    @Resource
    private ChatProviderFactory chatFactory;

    @Resource
    private ChatModelCache chatModelCache;

    @Resource
    private ChatStreamFinalizer chatStreamFinalizer;

    /**
     * 流式聊天：调用大模型并把响应编排为 SSE 事件流
     *
     * @param context 责任链上下文（消息列表、模型、密钥与聊天选项参数均由责任链装配）
     * @return SSE 事件流（会话事件流；客户端断连时联动释放模型调用）
     */
    public Flux<ServerSentEvent<String>> chat(ChatStreamContext context) {
        ChatStreamSession session = context.getSession();
        try {
            // 入口不变量校验（其余字段由调用方责任链校验 / 装配保证，url 允许为 null/空）
            Assert.notEmpty(context.getMessages(), "消息列表(messages)不能为空");
            Assert.hasText(context.getModel().getProvider(), "提供商(provider)不能为空");
            Assert.hasText(context.getApiKey().getApiKey(), "密钥(apiKey)不能为空");
            // 获取聊天提供商并装配流式模型与聊天请求
            ChatProvider provider = chatFactory.getOriginalProvider(context.getModel().getProvider());
            StreamingChatModel chatModel = this.resolveChatModel(context, provider);
            ChatRequest chatRequest = ChatRequest.builder()
                    .messages(context.getMessages())
                    .parameters(provider.buildChatOptions(context.getChatOptionsParam()))
                    .build();
            // LangChain4j Flow 流式接口 → Reactor（FlowAdapters 桥接）：订阅取消时取消信号沿
            // Reactive Streams → Flow 逐层下发，模型调用随之中断，避免断连后模型空跑
            Flux<ChatModelStreamingEvent> eventFlux = Flux.from(FlowAdapters.toPublisher(chatModel.chat(chatRequest)));
            // 订阅模型事件流驱动执行：事件经 toEvents 写入会话通道实时下发，终结信号（error / done）同样经会话通道推送
            Disposable modelSubscription = eventFlux
                    // 聚合正文 / 思考 / 用量，终结时回填助手消息终态并下发 tN 事件
                    .transform(flux -> this.chatStreamFinalizer.finalizeStream(flux, context))
                    // 将每个模型事件转为事件推送（思考内容 → thinking、正文 → text）
                    .doOnNext(event -> this.toEvents(event, session))
                    // 客户端取消时记录日志（占位消息回填由聚合器取消回调处理，下游模型 HTTP 调用经 Reactive Streams 取消逐层下发）
                    .doOnCancel(() -> log.warn("AI 流式聊天被客户端取消: conversationId={}", context.getConversation().getId()))
                    // 流式请求异常兜底：直接向 SSE 推送 error 事件，前端可识别并提示用户
                    .onErrorResume(error -> {
                        log.error("AI 流式聊天异常: conversationId={}, error={}", context.getConversation().getId(), error.getMessage());
                        session.emitError(error.getMessage());
                        return Flux.empty();
                    })
                    // 流结束：推送 done 事件
                    .concatWith(Flux.defer(() -> {
                        session.emitDone();
                        return Flux.empty();
                    }))
                    // 出口流终结（完成 / 异常 / 取消）时关闭会话事件流，保证 SSE 流整体完成
                    .doFinally(signal -> session.complete())
                    .subscribe();
            // 会话事件流：责任链中途事件 + 模型流经会话通道下发的实时事件 + 终结事件；
            // 客户端断连时联动释放模型调用订阅，避免断连后模型空跑
            return session.eventStream()
                    .doFinally(signal -> modelSubscription.dispose());
        } catch (Exception e) {
            // 前置逻辑异常：向会话推送 error + done，前端按既有事件序列处理
            log.error("AI 流式聊天前置逻辑异常: conversationId={}, error={}", context.getConversation().getId(), e.getMessage());
            session.emitError(e.getMessage());
            session.emitDone();
            return session.eventStream();
        }
    }

    /**
     * 将一个模型流式事件转为会话事件（思考内容 → thinking、正文 → text）
     *
     * @param event   模型流式事件（PartialResponse 正文 / PartialThinking 思考 / CompleteResponse 终结块）
     * @param session 流会话
     */
    private void toEvents(ChatModelStreamingEvent event, ChatStreamSession session) {
        if (event instanceof PartialResponse partialResponse) {
            String text = partialResponse.text();
            if (StrUtil.isNotEmpty(text)) {
                session.emitText(text);
            }
        } else if (event instanceof PartialThinking partialThinking) {
            String reasoning = partialThinking.text();
            if (StrUtil.isNotEmpty(reasoning)) {
                session.emitThinking(reasoning);
            }
        }
    }

    /**
     * 解析流式聊天模型（优先从缓存复用，避免每次请求重建 HTTP 客户端与连接池）
     *
     * @param context  责任链上下文（提供模型密钥信息）
     * @param provider 当前提供商策略（用于构建模型）
     * @return 流式聊天模型
     */
    private StreamingChatModel resolveChatModel(ChatStreamContext context, ChatProvider provider) {
        AiApiKey apiKey = context.getApiKey();
        return chatModelCache.getOrCreate(
                provider.getProviderName(),
                apiKey.getUrl(),
                apiKey.getApiKey(),
                () -> provider.buildStreamingChatModel(apiKey.getUrl(), apiKey.getApiKey())
        );
    }

}
