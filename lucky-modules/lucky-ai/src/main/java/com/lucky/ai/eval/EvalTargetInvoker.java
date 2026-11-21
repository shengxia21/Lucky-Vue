package com.lucky.ai.eval;

import cn.hutool.core.util.IdUtil;
import com.lucky.ai.agent.AgentRuntime;
import com.lucky.ai.domain.AiAgent;
import com.lucky.ai.domain.AiEvalDataset;
import com.lucky.ai.domain.dto.RagRequest;
import com.lucky.ai.domain.vo.RagAnswer;
import com.lucky.ai.enums.EvalTargetType;
import com.lucky.ai.constant.AiScenes;
import com.lucky.ai.constant.EvalLimits;
import com.lucky.ai.mapper.AiAgentMapper;
import com.lucky.ai.rag.RagService;
import com.lucky.ai.rag.retrieve.RetrievedChunk;
import com.lucky.ai.support.AiModelResolver;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.ChatResult;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.data.message.UserMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 被测目标调用器
 * <p>
 * 三种目标走不同链路：通用对话只调模型，知识库问答走检索增强，智能体走完整装配。
 * 这里刻意不复用对话接口，而是直接调底层服务，避免评测被 SSE 包装影响。
 *
 * @author lucky
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EvalTargetInvoker {

    private static final int DEFAULT_TOP_K = 5;

    private final AiModelResolver modelResolver;
    private final AiGateway aiGateway;
    private final RagService ragService;
    private final AgentRuntime agentRuntime;
    private final AiAgentMapper agentMapper;

    /**
     * 调用被测目标
     *
     * @param dataset  数据集，决定走哪条链路
     * @param question 问题
     */
    public EvalAnswer invoke(AiEvalDataset dataset, String question) {
        EvalTargetType type = EvalTargetType.ofNullable(dataset.getTargetType());
        if (type == null) {
            return EvalAnswer.failed("评测目标类型非法：" + dataset.getTargetType());
        }
        try {
            return switch (type) {
                case RAG -> invokeRag(dataset, question);
                case AGENT -> invokeAgent(dataset, question);
                case CHAT -> invokeChat(dataset, question);
            };
        } catch (Exception e) {
            log.warn("评测调用失败 dataset={} question={}", dataset.getDatasetId(), question, e);
            return EvalAnswer.failed(e.getMessage() == null ? "调用失败" : e.getMessage());
        }
    }

    private EvalAnswer invokeRag(AiEvalDataset dataset, String question) {
        RagRequest request = new RagRequest();
        request.setQuestion(question);
        request.setKbId(dataset.getKbId());
        request.setTopK(DEFAULT_TOP_K);
        request.setScene(StringUtils.isBlank(dataset.getScene()) ? AiScenes.RAG : dataset.getScene());
        RagAnswer answer = ragService.ask(request);
        List<RetrievedChunk> references = answer.references();
        return new EvalAnswer(
            answer.answer(),
            references.stream().map(chunk -> String.valueOf(chunk.docId())).distinct().toList(),
            references.stream().map(RetrievedChunk::docName).distinct().toList(),
            0, 0, null
        );
    }

    private EvalAnswer invokeAgent(AiEvalDataset dataset, String question) {
        if (dataset.getAgentId() == null) {
            throw new ServiceException("数据集未指定被测智能体");
        }
        AiAgent agent = agentMapper.selectById(dataset.getAgentId());
        if (agent == null) {
            throw new ServiceException("被测智能体不存在：" + dataset.getAgentId());
        }
        // 智能体只提供流式接口，评测侧同步收集完整答案再返回
        StringBuilder buffer = new StringBuilder();
        AtomicReference<Throwable> errorRef = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        agentRuntime.resolve(agent).stream(agent.getSystemPrompt(), question)
            .onPartialResponse(buffer::append)
            .onCompleteResponse(response -> latch.countDown())
            .onError(error -> {
                errorRef.set(error);
                latch.countDown();
            })
            .start();
        try {
            if (!latch.await(EvalLimits.AGENT_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new ServiceException("智能体执行超时（" + EvalLimits.AGENT_TIMEOUT_SECONDS + " 秒）");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceException("智能体执行被中断");
        }
        if (errorRef.get() != null) {
            throw new ServiceException("智能体执行失败：" + errorRef.get().getMessage());
        }
        return new EvalAnswer(buffer.toString(), List.of(), List.of(), 0, 0, null);
    }

    private EvalAnswer invokeChat(AiEvalDataset dataset, String question) {
        String scene = StringUtils.isBlank(dataset.getScene()) ? AiScenes.CHAT : dataset.getScene();
        List<ModelConfig> chain = modelResolver.resolveChain(scene);
        ChatResult result = aiGateway.chat(
            chain,
            List.of(UserMessage.from(question)),
            AiCallContext.of(IdUtil.fastSimpleUUID(), scene)
        );
        return new EvalAnswer(
            result.text(), List.of(), List.of(),
            result.promptTokens(), result.completionTokens(), null
        );
    }

}
