package com.lucky.ai.rag;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.hutool.core.util.IdUtil;
import com.lucky.ai.api.AiScenes;
import com.lucky.common.ai.event.SseEvents;
import com.lucky.ai.domain.bo.RagAskBo;
import com.lucky.ai.domain.vo.RagAnswer;
import com.lucky.ai.rag.retrieve.HybridRetriever;
import com.lucky.ai.rag.retrieve.RetrievedChunk;
import com.lucky.ai.model.AiModelResolver;
import com.lucky.ai.context.AiUserContext;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiCallContextHolder;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.runtime.ChatExecution;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * RAG 问答服务
 * <p>
 * 检索与生成解耦：先召回分片，再拼装带引用的提示词交给模型。
 * 提示词中明确要求「资料中没有就说明没有」，降低幻觉。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Service
@RequiredArgsConstructor
public class RagService {

    private static final long SSE_TIMEOUT_MS = 5 * 60 * 1000L;
    private static final int MAX_CONTEXT_CHARS = 6000;
    private static final int DEFAULT_TOP_K = 5;

    private static final String SYSTEM_PROMPT = """
        你是一名企业知识库助手。请严格依据用户提供的【参考资料】回答问题。

        要求：
        1. 只使用参考资料中的信息，不得编造或引入外部知识。
        2. 如果参考资料中没有答案，直接回答「根据现有资料无法回答该问题」，不要猜测。
        3. 引用信息时在句末标注来源编号，如 [1]。
        4. 回答使用简体中文，条理清晰，不要重复资料原文的长段落。
        """;

    private final HybridRetriever hybridRetriever;
    private final AiModelResolver modelResolver;
    private final AiGateway aiGateway;

    /**
     * 同步问答
     */
    public RagAnswer ask(RagAskBo request) {
        return ask(request, callContext(IdUtil.fastSimpleUUID(), request.getScene()));
    }

    /**
     * 同步问答，使用调用方给定的上下文
     * <p>
     * 评测等上游链路需要自己掌握 traceId（按用例归集用量与调用日志），因此允许传入已构建的上下文；
     * 场景也以上下文为准，保证路由与计量记在同一场景下。
     *
     * @param request     问答请求
     * @param callContext 调用上下文
     */
    public RagAnswer ask(RagAskBo request, AiCallContext callContext) {
        List<RetrievedChunk> chunks;
        AiCallContextHolder.set(callContext);
        try {
            chunks = hybridRetriever.retrieve(
                request.getQuestion(), resolveTopK(request.getTopK()), request.getKbId());
        } finally {
            AiCallContextHolder.clear();
        }
        if (chunks.isEmpty()) {
            return new RagAnswer("根据现有资料无法回答该问题。", List.of());
        }
        String answer = aiGateway.chat(
            resolveChain(callContext.scene()),
            buildMessages(request.getQuestion(), chunks),
            callContext
        ).text();
        return new RagAnswer(answer, chunks);
    }

    /**
     * 流式问答
     * <p>
     * 先推送 references 事件（引用分片），再推送 message 事件（增量内容）。
     */
    public SseEmitter stream(RagAskBo request) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        String traceId = IdUtil.fastSimpleUUID();
        AiCallContext callContext = callContext(traceId, request.getScene());
        ChatExecution execution = new ChatExecution();
        // 超时、连接异常、推送失败都要取消执行：否则用户已经关闭页面，服务端还在继续请求模型与降级
        emitter.onTimeout(() -> {
            log.warn("RAG SSE 超时，终止执行 traceId={}", traceId);
            execution.cancel();
            emitter.complete();
        });
        emitter.onError(e -> {
            log.info("RAG 连接异常，终止执行 traceId={} reason={}", traceId, e.getMessage());
            execution.cancel();
        });

        List<RetrievedChunk> chunks;
        List<ModelConfig> chain;
        // 检索阶段的向量化与本次问答共用 traceId，并带上请求用户
        AiCallContextHolder.set(callContext);
        try {
            chunks = hybridRetriever.retrieve(
                request.getQuestion(), resolveTopK(request.getTopK()), request.getKbId());
            chain = resolveChain(request.getScene());
        } catch (Exception e) {
            sendError(emitter, e, execution);
            emitter.complete();
            return emitter;
        } finally {
            AiCallContextHolder.clear();
        }

        send(emitter, SseEvents.REFERENCES, chunks, execution);

        if (chunks.isEmpty()) {
            send(emitter, SseEvents.MESSAGE, Map.of("content", "根据现有资料无法回答该问题。"), execution);
            send(emitter, SseEvents.DONE, Map.of("traceId", traceId), execution);
            emitter.complete();
            return emitter;
        }

        execution.bind(Thread.currentThread());
        try {
            aiGateway.stream(
                chain,
                buildMessages(request.getQuestion(), chunks),
                callContext,
                token -> send(emitter, SseEvents.MESSAGE, Map.of("content", token), execution),
                () -> {
                    if (execution.isCancelled()) {
                        return;
                    }
                    send(emitter, SseEvents.DONE, Map.of("traceId", traceId), execution);
                    emitter.complete();
                },
                error -> {
                    if (execution.isCancelled()) {
                        log.info("RAG 已取消，忽略执行异常 traceId={} reason={}", traceId, error.getMessage());
                        return;
                    }
                    log.warn("RAG 生成失败 traceId={}", traceId, error);
                    sendError(emitter, error, execution);
                    emitter.complete();
                },
                execution);
        } finally {
            execution.finish();
            // 中断标志会留在复用的容器线程上，必须清掉，避免影响后续请求
            Thread.interrupted();
        }
        return emitter;
    }

    /**
     * 检索测试，按当前用户可见范围召回分片
     * <p>
     * 只走向量化与检索，不调用生成模型，用于配置页验证知识库效果。
     *
     * @param kbId  指定知识库，为空时检索全部可见知识库
     * @param query 检索内容
     * @param topK  召回数量，为空时取默认值
     * @return 召回分片列表
     */
    public List<RetrievedChunk> search(Long kbId, String query, Integer topK) {
        if (StringUtils.isBlank(query)) {
            throw new ServiceException("检索内容不能为空");
        }
        int size = topK == null || topK <= 0 ? DEFAULT_TOP_K : Math.min(topK, 20);
        // 检索测试也会触发向量化，绑定上下文才能把用量记到当前用户名下
        AiUserContext user = AiUserContext.capture();
        AiCallContextHolder.set(AiCallContext.of(
            IdUtil.fastSimpleUUID(), AiScenes.RAG, user.userId(), user.deptId()));
        try {
            return hybridRetriever.retrieve(query, size, kbId);
        } finally {
            AiCallContextHolder.clear();
        }
    }

    /**
     * 构建调用上下文
     * <p>
     * 一次问答里的检索、向量化与生成必须共用同一个 traceId，
     * 否则调用日志里会出现多条互不关联的链路，排查时无法串联。
     *
     * @param traceId 链路标识
     * @param scene   请求指定的场景，为空时取默认 RAG 场景
     */
    private AiCallContext callContext(String traceId, String scene) {
        String target = StringUtils.isBlank(scene) ? AiScenes.RAG : scene;
        AiUserContext user = AiUserContext.capture();
        return AiCallContext.of(traceId, target, user.userId(), user.deptId());
    }

    private int resolveTopK(Integer topK) {
        if (topK == null || topK <= 0) {
            return DEFAULT_TOP_K;
        }
        return Math.min(topK, 20);
    }

    private List<ModelConfig> resolveChain(String scene) {
        // 评测流量场景带 eval: 前缀，路由解析必须回到原始业务场景，不能直接拿带前缀的场景查路由
        String routeScene = AiScenes.routeScene(scene);
        String target = routeScene == null || routeScene.isBlank() ? AiScenes.RAG : routeScene;
        try {
            return modelResolver.resolveChain(target);
        } catch (Exception e) {
            if (!AiScenes.CHAT.equals(target)) {
                log.warn("场景 {} 未配置路由，回退到 {}", target, AiScenes.CHAT);
                return modelResolver.resolveChain(AiScenes.CHAT);
            }
            throw new ServiceException("对话模型未配置，请先在路由管理中配置 chat 场景");
        }
    }

    private List<ChatMessage> buildMessages(String question, List<RetrievedChunk> chunks) {
        return List.of(
            SystemMessage.from(SYSTEM_PROMPT),
            UserMessage.from(buildUserPrompt(question, chunks))
        );
    }

    private String buildUserPrompt(String question, List<RetrievedChunk> chunks) {
        StringBuilder builder = new StringBuilder();
        builder.append("【参考资料】\n");
        int used = 0;
        for (int i = 0; i < chunks.size(); i++) {
            RetrievedChunk chunk = chunks.get(i);
            String block = "[" + (i + 1) + "] 来源：《" + chunk.docName() + "》第 " + (chunk.chunkIndex() + 1) + " 段\n"
                + chunk.content() + "\n\n";
            if (used + block.length() > MAX_CONTEXT_CHARS) {
                break;
            }
            builder.append(block);
            used += block.length();
        }
        builder.append("【问题】\n").append(question);
        return builder.toString();
    }

    /**
     * 推送错误事件
     * <p>
     * 异常的 message 可能为空（如部分网络异常），而 {@code Map.of} 不接受 null 值，
     * 直接塞进去会抛 NPE 并被推送失败分支吞掉，前端将永远等不到 error 事件、只能停在生成中。
     */
    private void sendError(SseEmitter emitter, Throwable error, ChatExecution execution) {
        send(emitter, SseEvents.ERROR, Map.of("message", errorMessage(error)), execution);
    }

    private String errorMessage(Throwable error) {
        if (error == null || error.getMessage() == null || error.getMessage().isBlank()) {
            return "执行失败";
        }
        return error.getMessage();
    }

    /**
     * 推送 SSE 事件
     * <p>
     * 写失败基本只有一种原因：客户端已经断开。因此把推送失败当作断开信号，立即请求取消执行，
     * 避免异常被吞掉后服务端继续消耗 Token。
     *
     * @param execution 执行句柄，尚未开始执行的场景可传 null
     */
    private void send(SseEmitter emitter, String name, Object data, ChatExecution execution) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
        } catch (Exception e) {
            if (e instanceof IOException) {
                log.debug("SSE 推送失败，客户端可能已断开：{} reason={}", name, e.getMessage());
            } else {
                log.warn("SSE 推送失败，事件载荷可能无法序列化：{} reason={}", name, e.getMessage());
            }
            if (execution != null) {
                execution.cancel();
            }
        }
    }

}
