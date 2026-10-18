package com.lucky.ai.capability.chat.stream;

import com.lucky.ai.capability.chat.chain.context.ChatStreamContext;
import com.lucky.ai.domain.AiChatMessage;
import com.lucky.ai.enums.FlowStatus;
import com.lucky.common.ai.chat.memory.ChatMemoryStore;
import dev.langchain4j.model.chat.response.ChatModelStreamingEvent;
import dev.langchain4j.model.output.TokenUsage;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.LocalDateTime;

/**
 * 聊天流终结处理器
 *
 * @author lucky
 */
@Slf4j
@Component
public class ChatStreamFinalizer {

    /**
     * 失败原因最大长度（对齐 ai_chat_message.error_message 列宽）
     */
    private static final int ERROR_MESSAGE_MAX_LENGTH = 500;

    @Resource
    private ChatMemoryStore<AiChatMessage> chatMemoryStore;

    /**
     * 装饰响应流：聚合内容并在终结时回填助手消息
     *
     * @param responseStream 大模型响应流（已完成超时控制）
     * @param context        责任链上下文（携带助手占位消息与流会话）
     * @return 装饰后的响应流
     */
    public Flux<ChatModelStreamingEvent> finalizeStream(Flux<ChatModelStreamingEvent> responseStream, ChatStreamContext context) {
        MessageAggregator aggregator = new MessageAggregator();
        return aggregator.aggregate(responseStream, result -> this.onTerminal(context, result));
    }

    /**
     * 聚合终结回调：正常完成 / 异常时同步回填，客户端取消时切换弹性线程异步回填
     *
     * @param context 责任链上下文
     * @param result  聚合结果（终态 + 已聚合内容）
     */
    private void onTerminal(ChatStreamContext context, MessageAggregator.AggregationResult result) {
        if (result.flowStatus() == FlowStatus.ABORTED) {
            Mono.fromRunnable(() -> this.persist(context, result))
                    .subscribeOn(Schedulers.boundedElastic())
                    .subscribe(null, e -> log.error("助手占位消息中断回填异常: conversationId={}", context.getConversation().getId(), e));
            return;
        }
        this.persist(context, result);
    }

    /**
     * 助手占位消息终结回填：按编号覆盖流状态、聚合内容与 token 用量，并下发 update-message 事件
     *
     * @param context 责任链上下文
     * @param result  聚合结果
     */
    private void persist(ChatStreamContext context, MessageAggregator.AggregationResult result) {
        AiChatMessage assistantMessage = context.getAssistantMessage();
        try {
            FlowStatus flowStatus = result.flowStatus();
            TokenUsage usage = result.usage();
            String errorMessage = result.errorMessage();
            if (errorMessage != null && errorMessage.length() > ERROR_MESSAGE_MAX_LENGTH) {
                errorMessage = errorMessage.substring(0, ERROR_MESSAGE_MAX_LENGTH);
            }
            // 取消且无实际消耗（首个携带用量分块前即中断）：token 视为未产生置空，不落库覆盖、不下发展示
            boolean noUsage = flowStatus == FlowStatus.ABORTED
                    && (usage == null || usage.totalTokenCount() == null || usage.totalTokenCount() == 0);
            // 回填对象仅携带需更新的字段（其余字段占位消息落库时已填充，依赖 updateById 非空字段覆盖策略），落库后占位消息终态即为聚合结果
            AiChatMessage message = new AiChatMessage();
            message.setId(assistantMessage.getId());
            message.setContent(result.content());
            message.setReasoningContent(result.reasoningContent());
            message.setFlowStatus(flowStatus.getValue());
            message.setErrorMessage(errorMessage);
            message.setPromptTokens(noUsage || usage == null ? null : usage.inputTokenCount());
            message.setCompletionTokens(noUsage || usage == null ? null : usage.outputTokenCount());
            message.setTotalTokens(noUsage || usage == null ? null : usage.totalTokenCount());
            message.setFinishTime(LocalDateTime.now());
            // 终结回填可能在异步线程执行，审计信息沿用占位消息落库时写入的用户信息（避免异步线程取不到登录用户被填充默认值）
            message.setUpdateBy(assistantMessage.getCreateBy());
            // 占位消息回填终态：非空字段覆盖
            this.chatMemoryStore.update(message);
            // 下发助手消息更新事件（仅携带终态补齐所需字段，含创建时间与完成时间），前端据此刷新占位气泡（含失败原因）
            context.getSession().emitUpdateAssistantMessage(message.getId(), assistantMessage.getReplyId(), assistantMessage.getProvider(), assistantMessage.getModel(),
                    message.getFlowStatus(), message.getErrorMessage(), message.getPromptTokens(), message.getCompletionTokens(),
                    message.getTotalTokens(), assistantMessage.getCreateTime(), message.getFinishTime());
        } catch (Exception e) {
            // 终结回填异常不影响 SSE 事件流
            log.error("助手占位消息终结回填异常: conversationId={}, assistantMessageId={}", context.getConversation().getId(), assistantMessage.getId(), e);
        }
    }

}
