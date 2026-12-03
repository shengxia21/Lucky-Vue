package com.lucky.ai.service.impl;

import cn.hutool.core.util.IdUtil;
import com.lucky.ai.agent.AgentRuntime;
import com.lucky.ai.config.AiChatExecutorConfig;
import com.lucky.ai.constant.AiScenes;
import com.lucky.ai.constant.SseEvents;
import com.lucky.ai.agent.support.ToolExecutionContext;
import com.lucky.ai.domain.AiAgent;
import com.lucky.ai.domain.dto.AgentChatRequest;
import com.lucky.ai.mapper.AiAgentMapper;
import com.lucky.ai.service.IAgentChatService;
import com.lucky.ai.support.AiUserContext;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.support.ResourceGrantChecker;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiCallContextHolder;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.service.TokenStream;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.MediaType;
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
@Service
public class AgentChatServiceImpl implements IAgentChatService {

    private static final long SSE_TIMEOUT_MS = 10 * 60 * 1000L;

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
    public SseEmitter chat(AgentChatRequest request) {
        AiAgent agent = resolveAgent(request);
        // 登录态只在请求线程有效，先抓取快照再提交异步任务
        AiUserContext userContext = AiUserContext.capture();
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        String traceId = IdUtil.fastSimpleUUID();
        emitter.onTimeout(emitter::complete);
        emitter.onError(e -> log.warn("智能体 SSE 异常 traceId={}", traceId, e));

        try {
            taskExecutor.execute(() -> execute(emitter, agent, traceId, request.getMessage(), userContext));
        } catch (RejectedExecutionException e) {
            // 并发额度用尽：必须给出明确提示并结束连接。
            // 若放任排队，用户会一直停在「思考中」，比直接拒绝体验更差。
            log.warn("对话并发已满，拒绝请求 traceId={} agent={}", traceId, agent.getAgentCode());
            send(emitter, SseEvents.ERROR, Map.of("message", BUSY_MESSAGE));
            emitter.complete();
        }
        return emitter;
    }

    private void execute(SseEmitter emitter, AiAgent agent, String traceId, String message, AiUserContext userContext) {
        long startAt = System.currentTimeMillis();
        AiUserContext.set(userContext);
        AiCallContextHolder.set(AiCallContext.of(traceId,
            StringUtils.isBlank(agent.getScene()) ? AiScenes.CHAT : agent.getScene(),
            userContext.userId(), userContext.deptId()));
        ToolExecutionContext.set(new ToolExecutionContext.Context(
            traceId,
            agent.getAgentId(),
            agent.getAgentCode(),
            event -> send(emitter, SseEvents.TOOL, toToolPayload(event))
        ));
        try {
            send(emitter, SseEvents.START, Map.of(
                "traceId", traceId,
                "agentName", nullSafe(agent.getAgentName())
            ));
            TokenStream stream = agentRuntime.resolve(agent).stream(agent.getSystemPrompt(), message);
            stream.onPartialResponse(token -> send(emitter, SseEvents.MESSAGE, Map.of("content", nullSafe(token))))
                .onCompleteResponse(response -> {
                    send(emitter, SseEvents.DONE, Map.of(
                        "traceId", traceId,
                        "elapsedMs", System.currentTimeMillis() - startAt
                    ));
                    emitter.complete();
                })
                .onError(error -> {
                    log.warn("智能体执行失败 traceId={} agent={}", traceId, agent.getAgentCode(), error);
                    send(emitter, SseEvents.ERROR,
                        Map.of("message", error.getMessage() == null ? "执行失败" : error.getMessage()));
                    emitter.complete();
                })
                .start();
        } catch (Exception e) {
            log.warn("智能体执行失败 traceId={} agent={}", traceId, agent.getAgentCode(), e);
            send(emitter, SseEvents.ERROR, Map.of("message", e.getMessage() == null ? "执行失败" : e.getMessage()));
            emitter.complete();
        } finally {
            ToolExecutionContext.clear();
            AiUserContext.clear();
            AiCallContextHolder.clear();
        }
    }

    private Map<String, Object> toToolPayload(ToolExecutionContext.ToolEvent event) {
        Map<String, Object> payload = new HashMap<>(event.payload());
        payload.put("type", event.type());
        payload.put("toolCode", event.toolCode());
        return payload;
    }

    private AiAgent resolveAgent(AgentChatRequest request) {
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

    private void send(SseEmitter emitter, String name, Object data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (Exception e) {
            log.debug("SSE 推送失败：{}", name);
        }
    }

    private String nullSafe(String value) {
        return value == null ? "" : value;
    }

}
