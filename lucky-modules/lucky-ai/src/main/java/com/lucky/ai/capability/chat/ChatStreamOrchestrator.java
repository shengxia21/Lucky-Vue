package com.lucky.ai.capability.chat;

import cn.hutool.core.util.StrUtil;
import com.lucky.ai.capability.chat.chain.context.ChatStreamContext;
import com.lucky.ai.capability.chat.stream.ChatStreamFinalizer;
import com.lucky.ai.capability.chat.stream.ChatStreamSession;
import com.lucky.ai.domain.AiApiKey;
import com.lucky.common.ai.factory.ChatProviderFactory;
import com.lucky.common.ai.provider.chat.ChatProvider;
import com.lucky.common.ai.utils.ChatModelCache;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Component;
import org.springframework.util.Assert;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;

/**
 * 聊天流编排器：装配模型客户端并编排流式响应
 *
 * @author lucky
 */
@Slf4j
@Component
public class ChatStreamOrchestrator {

    /**
     * 首 token 超时：模型排队 / 预处理可能需要较长时间，单独放宽，避免刚发起请求就被判定超时
     */
    private static final Duration FIRST_TOKEN_TIMEOUT = Duration.ofSeconds(60);

    /**
     * 间隔超时：首 token 到达后，相邻两个响应的最大间隔（模型 API 卡死时及时释放连接）
     */
    private static final Duration INTERVAL_TIMEOUT = Duration.ofSeconds(15);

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
            // 获取聊天提供商并装配 ChatClient
            ChatProvider provider = chatFactory.getOriginalProvider(context.getModel().getProvider());
            ChatClient chatClient = this.assembleChatClient(context, provider);
            // 订阅模型响应流驱动执行：chunk 数据经 toEvents 写入会话通道实时下发，终结信号（error / done）同样经会话通道推送
            Disposable modelSubscription = chatClient.prompt()
                    .messages(context.getMessages())
                    .stream()
                    .chatResponse()
                    // 超时控制区分首 token 与后续间隔；超时异常同样进入失败回填路径
                    .timeout(Mono.delay(FIRST_TOKEN_TIMEOUT, Schedulers.parallel()), item -> Mono.delay(INTERVAL_TIMEOUT, Schedulers.parallel()))
                    // 聚合正文 / 思考 / 用量，终结时回填助手消息终态并下发 tN 事件
                    .transform(flux -> this.chatStreamFinalizer.finalizeStream(flux, context, provider))
                    // 将每个 ChatResponse chunk 转为事件推送（思考内容 → thinking、正文 → text）
                    .doOnNext(response -> this.toEvents(response, provider, session))
                    // 客户端取消时记录日志（占位消息回填由聚合器取消回调处理，下游模型 HTTP 调用由 Reactor 自动取消）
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
     * 将一个模型响应分块转为会话事件（思考内容 → thinking、正文 → text）
     *
     * @param response 模型响应分块
     * @param provider 当前提供商策略（用于提取思考 / 正文内容）
     * @param session  流会话
     */
    private void toEvents(ChatResponse response, ChatProvider provider, ChatStreamSession session) {
        if (response.getResult() == null || response.getResult().getOutput() == null) {
            return;
        }
        AssistantMessage output = response.getResult().getOutput();
        String reasoning = provider.extractReasoningContent(output);
        if (StrUtil.isNotEmpty(reasoning)) {
            session.emitThinking(reasoning);
        }
        String text = provider.extractTextContent(output);
        if (StrUtil.isNotEmpty(text)) {
            session.emitText(text);
        }
    }

    /**
     * 装配 ChatClient
     *
     * @param context  责任链上下文（提供聊天选项参数与模型密钥信息）
     * @param provider 当前提供商策略（用于构建模型与选项）
     * @return 装配完成的 ChatClient
     */
    private ChatClient assembleChatClient(ChatStreamContext context, ChatProvider provider) {
        // 构建聊天选项
        ChatOptions chatOptions = provider.buildChatOptions(context.getChatOptionsParam());
        // 构建聊天模型（优先从缓存复用，避免每次请求重建 HTTP 客户端与连接池）
        AiApiKey apiKey = context.getApiKey();
        ChatModel chatModel = chatModelCache.getOrCreate(
                provider.getProviderName(),
                apiKey.getUrl(),
                apiKey.getApiKey(),
                () -> provider.buildChatModel(apiKey.getUrl(), apiKey.getApiKey())
        );
        return ChatClient.builder(chatModel)
                .defaultOptions(chatOptions)
                .build();
    }

}
