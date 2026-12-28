package com.lucky.ai.agent;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.lucky.ai.agent.assemble.StaticToolProvider;
import com.lucky.ai.agent.assemble.ToolAssembler;
import com.lucky.ai.mcp.McpClientManager;
import com.lucky.common.ai.runtime.FailoverStreamingChatModel;
import com.lucky.common.ai.runtime.MeteredStreamingChatModel;
import com.lucky.ai.api.AiScenes;
import com.lucky.ai.domain.AiAgent;
import com.lucky.ai.rag.retrieve.HybridRetriever;
import com.lucky.ai.rag.retrieve.RetrievedChunk;
import com.lucky.ai.model.AiModelResolver;
import com.lucky.ai.context.AiUserContext;
import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.ai.spi.AiCallContextPropagator;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.tool.ToolArgumentsErrorHandler;
import dev.langchain4j.service.tool.ToolExecutionErrorHandler;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 智能体运行时
 * <p>
 * 按数据库配置动态装配 AiServices：模型、工具、知识库三要素在运行时决定，
 * 而不是预先写死在代码里。装配结果按配置指纹缓存，配置一变缓存自然失效。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Service
@RequiredArgsConstructor
public class AgentRuntime {

    private static final int CACHE_LIMIT = 100;
    private static final int DEFAULT_MAX_STEPS = 5;
    private static final int RETRIEVE_TOP_K = 5;

    private final AiModelResolver modelResolver;
    private final ChatModelFactory chatModelFactory;
    private final AiGateway aiGateway;
    private final ToolAssembler toolAssembler;
    private final McpClientManager mcpClientManager;
    private final HybridRetriever hybridRetriever;
    private final List<AiCallContextPropagator> contextPropagators;

    private final Map<String, AgentAssistant> cache = new ConcurrentHashMap<>();

    /**
     * 获取（或装配）智能体
     *
     * @param agent 智能体配置
     */
    public AgentAssistant resolve(AiAgent agent) {
        String key = cacheKey(agent);
        AgentAssistant cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        if (cache.size() >= CACHE_LIMIT) {
            cache.clear();
        }
        AgentAssistant built = build(agent);
        cache.put(key, built);
        return built;
    }

    /**
     * 配置变更后清理该智能体的缓存
     */
    public void invalidate(Long agentId) {
        cache.keySet().removeIf(key -> key.startsWith(agentId + ":"));
    }

    public void invalidateAll() {
        cache.clear();
    }

    private AgentAssistant build(AiAgent agent) {
        List<ModelConfig> chain = resolveModelChain(agent);
        List<StreamingChatModel> models = new ArrayList<>(chain.size());
        for (ModelConfig config : chain) {
            models.add(new MeteredStreamingChatModel(
                chatModelFactory.streaming(config), config, aiGateway, contextPropagators));
        }
        // 多模型时按降级链逐级尝试，只包装单模型时保持原样
        StreamingChatModel model = models.size() == 1
            ? models.get(0)
            : new FailoverStreamingChatModel(chain, models);

        Map<ToolSpecification, ToolExecutor> tools = new LinkedHashMap<>();
        tools.putAll(toolAssembler.assemble(parseIds(agent.getToolIds())));
        tools.putAll(mcpClientManager.assemble(parseIds(agent.getMcpServerIds())));

        var builder = AiServices.builder(AgentAssistant.class)
            .streamingChatModel(model)
            // 参数生成错误回传给模型，让它自行修正后重试；工具执行异常默认不再把内部细节抛给模型
            .toolArgumentsErrorHandler(ToolArgumentsErrorHandler.sendExceptionMessageToLlm())
            .toolExecutionErrorHandler(ToolExecutionErrorHandler.failInvocationUnlessVisibleToLlm())
            .maxSequentialToolsInvocations(
                agent.getMaxSteps() == null || agent.getMaxSteps() <= 0 ? DEFAULT_MAX_STEPS : agent.getMaxSteps());

        if (!tools.isEmpty()) {
            builder.toolProvider(new StaticToolProvider(tools));
        }

        List<Long> kbIds = parseIds(agent.getKbIds());
        if (!kbIds.isEmpty()) {
            builder.contentRetriever(new AgentContentRetriever(hybridRetriever, kbIds));
        }

        log.info("装配智能体 agent={} 工具数={} 知识库={}", agent.getAgentCode(), tools.size(), kbIds);
        return builder.build();
    }

    /**
     * 解析模型降级链：优先使用智能体指定模型，否则按场景路由取整条降级链
     * <p>
     * 指定模型可用时把它放在链首，并追加场景路由中的备用模型（去重），
     * 使智能体与普通对话、RAG 一样具备主模型故障切换能力；场景未配置路由时只使用指定模型。
     */
    List<ModelConfig> resolveModelChain(AiAgent agent) {
        String scene = StringUtils.isBlank(agent.getScene()) ? AiScenes.CHAT : agent.getScene();
        if (agent.getModelId() != null) {
            // 指定模型同样受资源授权约束：未授权时回退到按授权过滤后的场景路由
            ModelConfig config = modelResolver.buildGrantedConfig(agent.getModelId());
            if (config != null) {
                List<ModelConfig> chain = new ArrayList<>();
                chain.add(config);
                for (ModelConfig backup : routeChainOrEmpty(scene)) {
                    if (!backup.modelId().equals(config.modelId())) {
                        chain.add(backup);
                    }
                }
                return chain;
            }
            log.warn("智能体指定模型不可用或未授权，回退到场景路由 agent={} modelId={}",
                agent.getAgentCode(), agent.getModelId());
        }
        List<ModelConfig> chain = modelResolver.resolveChain(scene);
        if (chain.isEmpty()) {
            throw new ServiceException("智能体没有可用模型：" + agent.getAgentCode());
        }
        return chain;
    }

    /**
     * 指定模型可用时尝试取场景路由作为备用模型来源；路由未配置不影响主模型使用
     */
    private List<ModelConfig> routeChainOrEmpty(String scene) {
        try {
            return modelResolver.resolveChain(scene);
        } catch (Exception e) {
            log.warn("智能体场景路由不可用，指定模型无备用模型 scene={} reason={}", scene, e.getMessage());
            return List.of();
        }
    }

    /**
     * 装配缓存键
     * <p>
     * 工具按用户权限过滤，因此权限指纹必须参与键：否则先装配的人会把
     * 自己的可见工具集缓存下来，后续用户直接复用，造成越权。
     * 提示词用 SHA-256 摘要参与键，避免 32 位 hashCode 碰撞导致不同配置共用装配结果。
     */
    private String cacheKey(AiAgent agent) {
        return agent.getAgentId() + ":"
            + digest(nullSafe(agent.getSystemPrompt())) + ":"
            + nullSafe(agent.getModelId()) + ":"
            + nullSafe(agent.getToolIds()) + ":"
            + nullSafe(agent.getMcpServerIds()) + ":"
            + nullSafe(agent.getKbIds()) + ":"
            + nullSafe(agent.getMaxSteps()) + ":"
            + AiUserContext.currentSignature();
    }

    private String digest(String text) {
        try {
            MessageDigest messageDigest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(messageDigest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 是 JDK 必备算法，不会走到这里；兜底返回原文，宁可键变长也不降级为短哈希
            return text;
        }
    }

    private String nullSafe(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    /**
     * 解析逗号分隔的ID列表
     */
    public static List<Long> parseIds(String ids) {
        if (StringUtils.isBlank(ids)) {
            return List.of();
        }
        List<Long> result = new ArrayList<>();
        for (String item : ids.split(",")) {
            String trimmed = item.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                result.add(Long.parseLong(trimmed));
            } catch (NumberFormatException e) {
                log.warn("配置ID格式非法，已忽略：{}", trimmed);
            }
        }
        return result;
    }

    /**
     * 知识库检索器：把混合检索结果转换为 LangChain4j 的 Content
     * <p>
     * 智能体可以绑定多个知识库，全部参与检索，可见范围与资源授权由 HybridRetriever 过滤。
     */
    record AgentContentRetriever(HybridRetriever retriever, List<Long> kbIds) implements ContentRetriever {

        @Override
        public List<Content> retrieve(Query query) {
            List<RetrievedChunk> chunks = retriever.retrieve(query.text(), RETRIEVE_TOP_K, kbIds);
            return chunks.stream().map(chunk -> Content.from(chunk.content())).toList();
        }

    }

}
