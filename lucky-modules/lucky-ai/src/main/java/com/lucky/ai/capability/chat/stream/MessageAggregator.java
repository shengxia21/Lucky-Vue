package com.lucky.ai.capability.chat.stream;

import com.lucky.ai.enums.FlowStatus;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.response.*;
import dev.langchain4j.model.output.TokenUsage;
import lombok.extern.slf4j.Slf4j;
import reactor.core.publisher.Flux;

import java.util.function.Consumer;

/**
 * 消息聚合器
 *
 * @author lucky
 */
@Slf4j
public class MessageAggregator {

    /**
     * 已接收的正文增量（失败 / 取消时兜底）
     */
    private final StringBuilder messageTextContent = new StringBuilder();

    /**
     * 已接收的思考增量（失败 / 取消时兜底）
     */
    private final StringBuilder reasoningContent = new StringBuilder();

    /**
     * 终端响应（成功路径由 CompleteResponse 写入）
     */
    private ChatResponse completeResponse;

    /**
     * 聚合流式事件：成功时取终端完整响应，失败 / 取消时取已接收的增量内容
     *
     * @param eventFlux  模型流式事件流（PartialResponse 正文 / PartialThinking 思考 / CompleteResponse 终结响应）
     * @param onTerminal 终结回调（完成 / 异常 / 取消均恰好触发一次）
     * @return 原事件流（透传，供下游实时转换 SSE 事件）
     */
    public Flux<ChatModelStreamingEvent> aggregate(Flux<ChatModelStreamingEvent> eventFlux, Consumer<AggregationResult> onTerminal) {
        return eventFlux
                .doOnNext(this::collect)
                .doOnComplete(() -> onTerminal.accept(this.buildResult(FlowStatus.COMPLETED, null)))
                .doOnError(error -> {
                    log.error("Aggregation Error", error);
                    onTerminal.accept(this.buildResult(FlowStatus.FAILED, error.getMessage()));
                })
                .doOnCancel(() -> onTerminal.accept(this.buildResult(FlowStatus.ABORTED, null)));
    }

    /**
     * 收集流式事件
     *
     * @param event 模型流式事件
     */
    private void collect(ChatModelStreamingEvent event) {
        if (event instanceof PartialResponse partialResponse) {
            if (partialResponse.text() != null) {
                messageTextContent.append(partialResponse.text());
            }
        } else if (event instanceof PartialThinking partialThinking) {
            if (partialThinking.text() != null) {
                reasoningContent.append(partialThinking.text());
            }
        } else if (event instanceof CompleteResponse complete) {
            this.completeResponse = complete.chatResponse();
        }
    }

    /**
     * 构建聚合结果：成功路径优先取终端完整响应，失败 / 取消路径取增量兜底内容
     *
     * @param flowStatus   消息流终态
     * @param errorMessage 失败原因（仅失败时有值）
     * @return 聚合结果
     */
    private AggregationResult buildResult(FlowStatus flowStatus, String errorMessage) {
        String content = messageTextContent.toString();
        String reasoning = reasoningContent.toString();
        TokenUsage usage = null;
        if (completeResponse != null) {
            usage = completeResponse.tokenUsage();
            if (flowStatus == FlowStatus.COMPLETED) {
                AiMessage aiMessage = completeResponse.aiMessage();
                if (aiMessage != null) {
                    // 终端响应缺字段时回退到增量内容，避免部分 provider 只填 toolCall 时丢失正文
                    content = aiMessage.text() == null ? content : aiMessage.text();
                    reasoning = aiMessage.thinking() == null ? reasoning : aiMessage.thinking();
                }
            }
        }
        return new AggregationResult(flowStatus, errorMessage, content, reasoning, usage);
    }

    /**
     * 聚合结果（流终结时产出）
     *
     * @param flowStatus       消息流终态（completed / failed / aborted）
     * @param errorMessage     失败原因（仅 failed 时有值）
     * @param content          正文（成功时为终端完整正文，失败 / 取消时为已接收的部分内容）
     * @param reasoningContent 思考内容（成功时为终端完整思考，失败 / 取消时为已接收的部分内容）
     * @param usage            Token 用量（成功时取终端响应，失败 / 取消时为 null）
     */
    public record AggregationResult(FlowStatus flowStatus, String errorMessage, String content, String reasoningContent,
                                    TokenUsage usage) {

    }

}
