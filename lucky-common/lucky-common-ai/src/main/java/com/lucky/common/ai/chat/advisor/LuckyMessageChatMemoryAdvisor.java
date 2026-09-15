package com.lucky.common.ai.chat.advisor;

import com.lucky.common.ai.chat.aggregator.LuckyChatClientMessageAggregator;
import com.lucky.common.ai.chat.aggregator.LuckyMessageAggregator;
import com.lucky.common.ai.chat.emitter.UpdateMessageEventEmitter;
import com.lucky.common.ai.chat.memory.LuckyChatMemory;
import com.lucky.common.ai.domain.ChatMessageMetadata;
import com.lucky.common.ai.domain.request.ChatRequest;
import com.lucky.common.ai.llm.chat.provider.ResponseContentExtractor;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.util.Assert;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Lucky 聊天记忆顾问
 *
 * @author lucky
 */
public class LuckyMessageChatMemoryAdvisor implements BaseAdvisor {

    private final LuckyChatMemory chatMemory;
    private final int order;
    private final Scheduler scheduler;
    private final ResponseContentExtractor extractor;
    private final UpdateMessageEventEmitter emitter;

    private LuckyMessageChatMemoryAdvisor(LuckyChatMemory chatMemory, int order, Scheduler scheduler, ResponseContentExtractor extractor, UpdateMessageEventEmitter emitter) {
        Assert.notNull(chatMemory, "chatMemory cannot be null");
        Assert.notNull(scheduler, "scheduler cannot be null");
        Assert.notNull(extractor, "extractor cannot be null");
        this.chatMemory = chatMemory;
        this.order = order;
        this.scheduler = scheduler;
        this.extractor = extractor;
        this.emitter = emitter;
    }

    private ChatRequest getRequest(Map<String, Object> context) {
        Assert.notNull(context, "context cannot be null");
        Assert.noNullElements(context.keySet().toArray(), "context cannot contain null keys");
        Assert.notNull(context.get(LuckyChatMemory.REQUEST), "chat_request cannot be null");
        return (ChatRequest) context.get(LuckyChatMemory.REQUEST);
    }

    @Override
    public int getOrder() {
        return this.order;
    }

    @Override
    public Scheduler getScheduler() {
        return this.scheduler;
    }

    @Override
    public ChatClientRequest before(ChatClientRequest chatClientRequest, AdvisorChain advisorChain) {
        ChatRequest request = this.getRequest(chatClientRequest.context());
        List<Message> memoryMessages = this.chatMemory.get(request.getConversationId(), request.getHistoryMessageCount());
        List<Message> processedMessages = new ArrayList<>(memoryMessages);
        processedMessages.addAll(chatClientRequest.prompt().getInstructions());

        for (int i = 0; i < processedMessages.size(); ++i) {
            if (processedMessages.get(i) instanceof SystemMessage) {
                Message systemMessage = processedMessages.remove(i);
                processedMessages.add(0, systemMessage);
                break;
            }
        }

        ChatClientRequest processedChatClientRequest = chatClientRequest.mutate().prompt(chatClientRequest.prompt().mutate().messages(processedMessages).build()).build();
        Message userMessage = processedChatClientRequest.prompt().getLastUserOrToolResponseMessage();
        // 保存用户消息：t0 立即回调发射器下发 update 事件；用户消息编号由记忆实现写入上下文，供 after 阶段建立回复关系
        ChatMessageMetadata userMessageMetadata = this.chatMemory.addUserMessage(processedChatClientRequest.context(), userMessage);
        if (this.emitter != null) {
            this.emitter.onMessageSaved(MessageType.USER, userMessageMetadata);
        }
        return processedChatClientRequest;
    }

    @Override
    public ChatClientResponse after(ChatClientResponse chatClientResponse, AdvisorChain advisorChain) {
        List<Message> assistantMessages = new ArrayList<>();
        LuckyMessageAggregator.DefaultUsage usage = null;
        if (chatClientResponse.chatResponse() != null) {
            assistantMessages = chatClientResponse.chatResponse().getResults().stream().map((g) -> (Message) g.getOutput()).toList();
            usage = (LuckyMessageAggregator.DefaultUsage) chatClientResponse.chatResponse().getMetadata().getUsage();
        }

        // 保存助手消息：tN 回调发射器下发 update 事件；回复编号由记忆实现从上下文回读
        ChatMessageMetadata assistantMessageMetadata = this.chatMemory.addAssistantMessage(chatClientResponse.context(), usage, assistantMessages);
        if (this.emitter != null) {
            this.emitter.onMessageSaved(MessageType.ASSISTANT, assistantMessageMetadata);
        }
        return chatClientResponse;
    }

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest chatClientRequest, StreamAdvisorChain streamAdvisorChain) {
        Scheduler scheduler = this.getScheduler();
        Mono<ChatClientRequest> var10000 = Mono.just(chatClientRequest).publishOn(scheduler).map((request) -> this.before(request, streamAdvisorChain));
        Objects.requireNonNull(streamAdvisorChain);
        return var10000.flatMapMany(streamAdvisorChain::nextStream).transform((flux) -> (new LuckyChatClientMessageAggregator()).aggregateChatClientResponse(flux, extractor, (response) -> this.after(response, streamAdvisorChain)));
    }

    public static Builder builder(LuckyChatMemory chatMemory, ResponseContentExtractor extractor) {
        return new Builder(chatMemory, extractor);
    }

    public static final class Builder {

        private int order = Advisor.DEFAULT_CHAT_MEMORY_PRECEDENCE_ORDER;
        private Scheduler scheduler;
        private final LuckyChatMemory chatMemory;
        private final ResponseContentExtractor extractor;
        private UpdateMessageEventEmitter emitter;

        private Builder(LuckyChatMemory chatMemory, ResponseContentExtractor extractor) {
            Assert.notNull(chatMemory, "chatMemory cannot be null");
            Assert.notNull(extractor, "extractor cannot be null");
            this.chatMemory = chatMemory;
            this.extractor = extractor;
            this.scheduler = BaseAdvisor.DEFAULT_SCHEDULER;
        }

        public Builder order(int order) {
            this.order = order;
            return this;
        }

        public Builder scheduler(Scheduler scheduler) {
            this.scheduler = scheduler;
            return this;
        }

        public Builder emitter(UpdateMessageEventEmitter emitter) {
            this.emitter = emitter;
            return this;
        }

        public LuckyMessageChatMemoryAdvisor build() {
            return new LuckyMessageChatMemoryAdvisor(this.chatMemory, this.order, this.scheduler, this.extractor, this.emitter);
        }

    }

}
