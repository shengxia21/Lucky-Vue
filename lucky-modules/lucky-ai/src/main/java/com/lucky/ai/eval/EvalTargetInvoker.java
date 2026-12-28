package com.lucky.ai.eval;

import com.lucky.ai.support.AiRetrievalConstants;
import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.hutool.core.util.IdUtil;
import com.lucky.ai.agent.AgentRuntime;
import com.lucky.ai.context.AiExecutionScope;
import com.lucky.ai.context.ToolExecutionContext;
import com.lucky.ai.domain.AiAgent;
import com.lucky.ai.domain.AiEvalDataset;
import com.lucky.ai.domain.bo.RagAskBo;
import com.lucky.ai.domain.vo.RagAnswer;
import com.lucky.ai.enums.EvalTargetType;
import com.lucky.ai.api.AiScenes;
import com.lucky.ai.mapper.AiAgentMapper;
import com.lucky.ai.mapper.AiInvocationLogMapper;
import com.lucky.ai.rag.RagService;
import com.lucky.ai.rag.retrieve.RetrievedChunk;
import com.lucky.ai.model.AiModelResolver;
import com.lucky.ai.context.AiUserContext;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.ChatResult;
import com.lucky.common.ai.runtime.ChatExecution;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.data.message.UserMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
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
@ConditionalOnAiEnabled
@Component
@RequiredArgsConstructor
public class EvalTargetInvoker {

    /**
     * 超时取消后等待流真正收尾的宽限时间（秒）
     */
    private static final long CANCEL_GRACE_SECONDS = 1;

    private final AiModelResolver modelResolver;
    private final AiGateway aiGateway;
    private final RagService ragService;
    private final AgentRuntime agentRuntime;
    private final AiAgentMapper agentMapper;
    private final AiInvocationLogMapper logMapper;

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
        String scene = StringUtils.isBlank(dataset.getScene()) ? AiScenes.RAG : dataset.getScene();
        RagAskBo request = new RagAskBo();
        request.setQuestion(question);
        request.setKbId(dataset.getKbId());
        request.setTopK(AiRetrievalConstants.DEFAULT_TOP_K);
        request.setScene(scene);
        // 上下文由评测侧生成，traceId 才能按用例归集用量与调用日志
        AiCallContext context = callContext(scene);
        RagAnswer answer = ragService.ask(request, context);
        List<RetrievedChunk> references = answer.references();
        return new EvalAnswer(
            answer.answer(),
            references.stream().map(chunk -> String.valueOf(chunk.docId())).distinct().toList(),
            references.stream().map(RetrievedChunk::docName).distinct().toList(),
            totalTokensOf(context.traceId()),
            costOf(context.traceId()),
            null
        );
    }

    /**
     * 智能体：走完整装配链路，含工具调用与知识库检索
     */
    private EvalAnswer invokeAgent(AiEvalDataset dataset, String question) {
        if (dataset.getAgentId() == null) {
            throw new ServiceException("数据集未指定被测智能体");
        }
        AiAgent agent = agentMapper.selectById(dataset.getAgentId());
        if (agent == null) {
            throw new ServiceException("被测智能体不存在：" + dataset.getAgentId());
        }
        String scene = StringUtils.isBlank(agent.getScene()) ? AiScenes.CHAT : agent.getScene();
        // 智能体只提供流式接口，评测侧同步收集完整答案再返回
        StringBuilder buffer = new StringBuilder();
        AtomicReference<Throwable> errorRef = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        // 一次用例内的多轮工具调用共用一个 traceId，调用日志里才能按用例串成一条链路；
        // 计量由 MeteredStreamingChatModel 从线程上下文取，不绑定则整段用量既不记日志也不计配额
        AiCallContext context = callContext(scene);
        ChatExecution execution = new ChatExecution();
        // 工具审计与取消信号都依赖线程上下文：不绑定则 ai_tool_invocation 的
        // trace_id / agent_id / agent_code 三列全部落空，超时后也无法让在途工具与后续轮次停下来
        ToolExecutionContext.Context toolContext = new ToolExecutionContext.Context(
            context.traceId(), agent.getAgentId(), agent.getAgentCode(), null, execution::isCancelled);
        boolean timedOut = false;
        try (AiExecutionScope ignored = AiExecutionScope.open(context, toolContext, execution)) {
            agentRuntime.resolve(agent).stream(agent.getSystemPrompt(), question)
                .onPartialResponse(buffer::append)
                .onCompleteResponse(response -> latch.countDown())
                .onError(error -> {
                    errorRef.set(error);
                    latch.countDown();
                })
                .start();
            if (!latch.await(agentTimeoutSeconds(), TimeUnit.SECONDS)) {
                timedOut = true;
                // 超时先发取消信号：在途与后续工具调用被跳过、下一轮模型请求直接结束，
                // 模型包装层在回调线程上仍持有上下文快照，不会因评测线程清理而丢失评测标记
                execution.cancel();
                // 留出短暂宽限让被取消的流走完回调，再退出作用域
                latch.await(CANCEL_GRACE_SECONDS, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            execution.cancel();
            throw new ServiceException("智能体执行被中断");
        } finally {
            execution.finish();
        }
        if (timedOut) {
            throw new ServiceException("智能体执行超时（" + agentTimeoutSeconds() + " 秒）");
        }
        if (errorRef.get() != null) {
            throw new ServiceException("智能体执行失败：" + errorRef.get().getMessage());
        }
        return new EvalAnswer(buffer.toString(), List.of(), List.of(),
            totalTokensOf(context.traceId()), costOf(context.traceId()), null);
    }

    /**
     * 智能体单条用例的等待上限（秒），独立成方法便于测试模拟超时
     */
    protected long agentTimeoutSeconds() {
        return EvalLimits.AGENT_TIMEOUT_SECONDS;
    }

    /**
     * 通用对话：只调模型本身，不经检索与工具装配
     */
    private EvalAnswer invokeChat(AiEvalDataset dataset, String question) {
        String scene = StringUtils.isBlank(dataset.getScene()) ? AiScenes.CHAT : dataset.getScene();
        List<ModelConfig> chain = modelResolver.resolveChain(scene);
        AiCallContext context = callContext(scene);
        ChatResult result = aiGateway.chat(
            chain,
            List.of(UserMessage.from(question)),
            context
        );
        return new EvalAnswer(
            result.text(), List.of(), List.of(),
            result.promptTokens() + result.completionTokens(),
            costOf(context.traceId()), null
        );
    }

    /**
     * 构建单次模型调用的上下文
     * <p>
     * 评测由后台线程执行，Sa-Token 登录态不可回读，用户信息取自随任务带入的
     * {@link AiUserContext} 快照；不带上用户时，调用日志与配额只会落到部门和全局两层，
     * 用户侧的用量与限额都会漏算。
     *
     * @param scene 业务场景
     */
    private AiCallContext callContext(String scene) {
        AiUserContext user = AiUserContext.capture();
        return AiCallContext.of(IdUtil.fastSimpleUUID(), AiScenes.evalScene(scene), user.userId(), user.deptId());
    }

    /**
     * 汇总一次用例的 Token 用量
     * <p>
     * 一次用例可能触发多次模型调用（检索向量化、多轮工具调用），按 traceId 汇总调用日志
     * 比各链路自行上报更不容易漏计。
     *
     * @param traceId 链路标识
     */
    private int totalTokensOf(String traceId) {
        return (int) logMapper.sumTokensByTraceId(traceId);
    }

    /**
     * 汇总一次用例的成本
     * <p>
     * 与 Token 同源：成本随调用日志按条落库，这里按 traceId 相加，
     * 因此检索向量化、多轮工具调用的花费都不会漏。
     *
     * @param traceId 链路标识
     */
    private BigDecimal costOf(String traceId) {
        return logMapper.sumCostByTraceId(traceId);
    }

}
