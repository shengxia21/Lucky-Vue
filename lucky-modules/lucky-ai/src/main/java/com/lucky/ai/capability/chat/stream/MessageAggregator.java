package com.lucky.ai.capability.chat.stream;

import com.lucky.ai.enums.FlowStatus;
import com.lucky.common.ai.provider.chat.ResponseContentExtractor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import reactor.core.publisher.Flux;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * 消息聚合器
 *
 * @author lucky
 */
@Slf4j
public class MessageAggregator {

    public Flux<ChatResponse> aggregate(Flux<ChatResponse> fluxChatResponse, ResponseContentExtractor extractor, Consumer<AggregationResult> onTerminal) {
        AtomicReference<StringBuilder> messageTextContentRef = new AtomicReference<>(new StringBuilder());
        AtomicReference<StringBuilder> reasoningContentRef = new AtomicReference<>(new StringBuilder());
        AtomicReference<Integer> metadataUsagePromptTokensRef = new AtomicReference<>(0);
        AtomicReference<Integer> metadataUsageGenerationTokensRef = new AtomicReference<>(0);
        AtomicReference<Integer> metadataUsageTotalTokensRef = new AtomicReference<>(0);
        return fluxChatResponse.doOnSubscribe((subscription) -> {
            messageTextContentRef.set(new StringBuilder());
            reasoningContentRef.set(new StringBuilder());
            metadataUsagePromptTokensRef.set(0);
            metadataUsageGenerationTokensRef.set(0);
            metadataUsageTotalTokensRef.set(0);
        }).doOnNext((chatResponse) -> {
            if (chatResponse.getResult() == null || chatResponse.getResult().getOutput() == null) {
                return;
            }
            String textContent = extractor.extractTextContent(chatResponse.getResult().getOutput());
            if (textContent != null) {
                messageTextContentRef.get().append(textContent);
            }
            String reasoningContent = extractor.extractReasoningContent(chatResponse.getResult().getOutput());
            if (reasoningContent != null) {
                reasoningContentRef.get().append(reasoningContent);
            }
            if (chatResponse.getMetadata() != null && chatResponse.getMetadata().getUsage() != null) {
                Usage usage = chatResponse.getMetadata().getUsage();
                metadataUsagePromptTokensRef.set(usage.getPromptTokens() > 0 ? usage.getPromptTokens() : metadataUsagePromptTokensRef.get());
                metadataUsageGenerationTokensRef.set(usage.getCompletionTokens() > 0 ? usage.getCompletionTokens() : metadataUsageGenerationTokensRef.get());
                metadataUsageTotalTokensRef.set(usage.getTotalTokens() > 0 ? usage.getTotalTokens() : metadataUsageTotalTokensRef.get());
            }
        }).doOnComplete(() ->
                onTerminal.accept(this.buildResult(FlowStatus.COMPLETED, null, messageTextContentRef, reasoningContentRef, metadataUsagePromptTokensRef, metadataUsageGenerationTokensRef, metadataUsageTotalTokensRef))
        ).doOnError((e) -> {
            log.error("Aggregation Error", e);
            onTerminal.accept(this.buildResult(FlowStatus.FAILED, e.getMessage(), messageTextContentRef, reasoningContentRef, metadataUsagePromptTokensRef, metadataUsageGenerationTokensRef, metadataUsageTotalTokensRef));
        }).doOnCancel(() ->
                onTerminal.accept(this.buildResult(FlowStatus.ABORTED, null, messageTextContentRef, reasoningContentRef, metadataUsagePromptTokensRef, metadataUsageGenerationTokensRef, metadataUsageTotalTokensRef))
        );
    }

    /**
     * 构建聚合结果：终态 + 已聚合的正文 / 思考 / token 用量
     *
     * @param flowStatus            消息流终态
     * @param errorMessage          失败原因（仅失败时有值）
     * @param messageTextContentRef 正文聚合引用
     * @param reasoningContentRef   思考内容聚合引用
     * @param promptTokensRef       提示词 token 引用
     * @param generationTokensRef   生成 token 引用
     * @param totalTokensRef        总 token 引用
     * @return 聚合结果
     */
    private AggregationResult buildResult(FlowStatus flowStatus, String errorMessage, AtomicReference<StringBuilder> messageTextContentRef, AtomicReference<StringBuilder> reasoningContentRef, AtomicReference<Integer> promptTokensRef, AtomicReference<Integer> generationTokensRef, AtomicReference<Integer> totalTokensRef) {
        DefaultUsage usage = new DefaultUsage(promptTokensRef.get(), generationTokensRef.get(), totalTokensRef.get());
        return new AggregationResult(flowStatus, errorMessage, messageTextContentRef.get().toString(), reasoningContentRef.get().toString(), usage);
    }

    /**
     * 聚合结果（流终结时产出）
     *
     * @param flowStatus       消息流终态（completed / failed / aborted）
     * @param errorMessage     失败原因（仅 failed 时有值）
     * @param content          聚合正文（失败 / 取消时为已接收的部分内容）
     * @param reasoningContent 聚合思考内容（失败 / 取消时为已接收的部分内容）
     * @param usage            token 用量
     */
    public record AggregationResult(FlowStatus flowStatus, String errorMessage, String content, String reasoningContent,
                                    DefaultUsage usage) {

    }

    public record DefaultUsage(Integer promptTokens, Integer completionTokens, Integer totalTokens) implements Usage {

        public Integer getPromptTokens() {
            return this.promptTokens();
        }

        public Integer getCompletionTokens() {
            return this.completionTokens();
        }

        public Integer getTotalTokens() {
            return this.totalTokens();
        }

        public Map<String, Integer> getNativeUsage() {
            Map<String, Integer> usage = new HashMap<>();
            usage.put("promptTokens", this.promptTokens());
            usage.put("completionTokens", this.completionTokens());
            usage.put("totalTokens", this.totalTokens());
            return usage;
        }

    }

}
