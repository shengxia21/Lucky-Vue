package com.lucky.ai.service.impl;

import com.lucky.ai.support.AiRetrievalConstants;
import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.hutool.core.util.IdUtil;
import com.lucky.ai.agent.AgentRuntime;
import com.lucky.ai.config.AiChatExecutorConfig;
import com.lucky.ai.context.AiExecutionScope;
import com.lucky.common.ai.runtime.ChatExecution;
import com.lucky.ai.context.ToolExecutionContext;
import com.lucky.ai.api.AiScenes;
import com.lucky.common.ai.event.SseEvents;
import com.lucky.ai.domain.AiAgent;
import com.lucky.ai.domain.bo.AgentChatBo;
import com.lucky.ai.mapper.AiAgentMapper;
import com.lucky.ai.service.IAgentChatService;
import com.lucky.ai.support.SseEventSender;
import com.lucky.ai.context.AiUserContext;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.grant.ResourceGrantChecker;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.service.TokenStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;

/**
 * 智能体对话服务实现
 * <p>
 * 智能体调用是同步阻塞的（工具可能多轮调用），因此放到独立线程执行，
 * 主线程立即返回 SSE 连接，再把过程事件推给前端。
 * <p>
 * 线程池与后台任务隔离（见 {@link AiChatExecutorConfig}）：对话是用户在前台等的任务，
 * 不能被文档索引、评测这类批处理挤占；并发用尽时直接以 SSE 错误事件告知，
 * 而不是让用户对着「思考中」无限等待。
 * <p>
 * 工具执行的线程与对话线程一致，这也是 {@link ToolExecutionContext} 采用
 * ThreadLocal 传参的前提。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Service
public class AgentChatServiceImpl implements IAgentChatService {

    /**
     * 并发额度用尽时返回给前端的提示
     */
    private static final String BUSY_MESSAGE = "当前使用人数较多，请稍后重试";

    private final AiAgentMapper agentMapper;
    private final AgentRuntime agentRuntime;
    private final TaskExecutor taskExecutor;
    private final ResourceGrantChecker resourceGrantChecker;

    public AgentChatServiceImpl(AiAgentMapper agentMapper,
                                AgentRuntime agentRuntime,
                                @Qualifier(AiChatExecutorConfig.EXECUTOR_BEAN) TaskExecutor taskExecutor,
                                ResourceGrantChecker resourceGrantChecker) {
        this.agentMapper = agentMapper;
        this.agentRuntime = agentRuntime;
        this.taskExecutor = taskExecutor;
        this.resourceGrantChecker = resourceGrantChecker;
    }

    @Override
    public SseEmitter chat(AgentChatBo request) {
        AiAgent agent = resolveAgent(request);
        // 登录态只在请求线程有效，先抓取快照再提交异步任务
        AiUserContext userContext = AiUserContext.capture();
        SseEmitter emitter = new SseEmitter(AiRetrievalConstants.AGENT_SSE_TIMEOUT_MILLIS);
        String traceId = IdUtil.fastSimpleUUID();
        ChatExecution execution = new ChatExecution();
        // 连接断开或超时都要终止执行：否则用户已经关掉页面，服务端还在继续要 token、调工具
        emitter.onTimeout(() -> {
            log.warn("对话 SSE 超时，终止执行 traceId={}", traceId);
            execution.cancel();
            emitter.complete();
        });
        emitter.onError(e -> {
            log.info("对话连接已断开，终止执行 traceId={} reason={}", traceId, e.getMessage());
            execution.cancel();
        });

        try {
            taskExecutor.execute(() -> execute(emitter, agent, traceId, request.getMessage(), userContext, execution));
        } catch (RejectedExecutionException e) {
            // 并发额度用尽：必须给出明确提示并结束连接。
            // 若放任排队，用户会一直停在「思考中」，比直接拒绝体验更差。
            log.warn("对话并发已满，拒绝请求 traceId={} agent={}", traceId, agent.getAgentCode());
            SseEventSender.send(emitter, SseEvents.ERROR, Map.of("message", BUSY_MESSAGE), null);
            emitter.complete();
        }
        return emitter;
    }

    private void execute(SseEmitter emitter, AiAgent agent, String traceId, String message,
                         AiUserContext userContext, ChatExecution execution) {
        long startAt = System.currentTimeMillis();
        execution.bind(Thread.currentThread());
        AiUserContext.set(userContext);
        AiCallContext callContext = AiCallContext.of(traceId,
            StringUtils.isBlank(agent.getScene()) ? AiScenes.CHAT : agent.getScene(),
            userContext.userId(), userContext.deptId());
        ToolExecutionContext.Context toolContext = new ToolExecutionContext.Context(
            traceId,
            agent.getAgentId(),
            agent.getAgentCode(),
            event -> SseEventSender.send(emitter, SseEvents.TOOL, toToolPayload(event), execution),
            execution::isCancelled
        );
        try (AiExecutionScope ignored = AiExecutionScope.open(callContext, toolContext, execution)) {
            // 断开发生在任务排队期间：此时没必要再启动一次模型调用
            if (execution.isCancelled()) {
                log.info("对话在开始前已取消 traceId={}", traceId);
                return;
            }
            SseEventSender.send(emitter, SseEvents.START, Map.of(
                "traceId", traceId,
                "agentName", nullSafe(agent.getAgentName())
            ), execution);
            TokenStream stream = agentRuntime.resolve(agent).stream(agent.getSystemPrompt(), message);
            stream.onPartialResponse(token -> {
                    if (execution.isCancelled()) {
                        return;
                    }
                    SseEventSender.send(emitter, SseEvents.MESSAGE, Map.of("content", nullSafe(token)), execution);
                })
                .onCompleteResponse(response -> {
                    if (execution.isCancelled()) {
                        return;
                    }
                    SseEventSender.send(emitter, SseEvents.DONE, Map.of(
                        "traceId", traceId,
                        "elapsedMs", System.currentTimeMillis() - startAt
                    ), execution);
                    emitter.complete();
                })
                .onError(error -> {
                    if (execution.isCancelled()) {
                        log.info("对话已取消，忽略执行异常 traceId={} reason={}", traceId, error.getMessage());
                        return;
                    }
                    log.warn("智能体执行失败 traceId={} agent={}", traceId, agent.getAgentCode(), error);
                    SseEventSender.error(emitter, error, execution);
                    emitter.complete();
                })
                .start();
        } catch (Exception e) {
            if (execution.isCancelled()) {
                log.info("对话已取消，忽略执行异常 traceId={} reason={}", traceId, e.getMessage());
                return;
            }
            log.warn("智能体执行失败 traceId={} agent={}", traceId, agent.getAgentCode(), e);
            SseEventSender.error(emitter, e, execution);
            emitter.complete();
        } finally {
            execution.finish();
            // 中断标志会留在复用的线程上，必须清掉，否则下一个任务可能带着中断状态启动
            Thread.interrupted();
            AiUserContext.clear();
        }
    }

    private Map<String, Object> toToolPayload(ToolExecutionContext.ToolEvent event) {
        Map<String, Object> payload = new HashMap<>(event.payload());
        payload.put("type", event.type());
        payload.put("toolCode", event.toolCode());
        return payload;
    }

    private AiAgent resolveAgent(AgentChatBo request) {
        AiAgent agent = null;
        if (request.getAgentId() != null) {
            agent = agentMapper.selectById(request.getAgentId());
        } else if (StringUtils.isNotBlank(request.getAgentCode())) {
            agent = agentMapper.selectByAgentCode(request.getAgentCode());
        }
        if (agent == null) {
            throw new ServiceException("智能体不存在，请检查 agentId 或 agentCode");
        }
        if (!SystemConstants.NORMAL.equals(agent.getStatus())) {
            throw new ServiceException("智能体已停用：" + agent.getAgentName());
        }
        // 资源授权与菜单权限并行：能进页面不代表能用这个智能体
        resourceGrantChecker.assertAccess(ResourceGrantType.AGENT, agent.getAgentId(), agent.getAgentName());
        return agent;
    }

    private String nullSafe(String value) {
        return value == null ? "" : value;
    }

}
