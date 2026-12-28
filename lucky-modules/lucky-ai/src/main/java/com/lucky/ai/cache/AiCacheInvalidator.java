package com.lucky.ai.cache;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.lucky.ai.agent.AgentRuntime;
import com.lucky.ai.mcp.McpClientManager;
import com.lucky.ai.model.AiModelResolver;
import com.lucky.common.ai.factory.ChatModelFactory;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;

/**
 * AI 配置缓存失效广播
 * <p>
 * 模型实例、计价、智能体装配、MCP 连接与工具等缓存都在各自节点本地 JVM 中。
 * 多实例部署时，任一节点修改配置后必须让其余节点同步失效，否则会出现
 * 「这台机器改了密钥/智能体，另一台还在用旧配置」的不一致。
 * <p>
 * 这里统一收口配置变更的失效动作：先清本节点缓存，再通过 Redis 发布订阅广播给所有节点；
 * 接收端按消息类型幂等清理缓存。广播失败只记日志，不影响配置保存，但本节点缓存已清理。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Component
@RequiredArgsConstructor
public class AiCacheInvalidator implements DisposableBean {

    /**
     * 缓存失效广播主题
     */
    public static final String TOPIC = "ai:cache:invalidate";

    private static final String MSG_MODELS = "MODELS";

    private static final String MSG_ROUTES = "ROUTES";

    private static final String MSG_TOOLS = "TOOLS";

    private static final String MSG_AGENT_RUNTIME = "AGENTS";

    private static final String MSG_AGENT_PREFIX = "AGENT:";

    private static final String MSG_MCP_PREFIX = "MCP:";

    private final RedissonClient redissonClient;
    private final ChatModelFactory chatModelFactory;
    private final ModelPriceCache modelPriceCache;
    private final AgentRuntime agentRuntime;
    private final McpClientManager mcpClientManager;
    private final AiModelResolver modelResolver;

    private RTopic topic;

    private Integer listenerId;

    /**
     * 订阅广播主题；应用启动后注册一次监听
     */
    @PostConstruct
    public void init() {
        topic = redissonClient.getTopic(TOPIC, StringCodec.INSTANCE);
        listenerId = topic.addListener(String.class, (channel, message) -> apply(message));
        log.info("AI 缓存失效广播已订阅 topic={}", TOPIC);
    }

    /**
     * 模型、厂商或密钥配置变更：模型实例、计价缓存与智能体装配缓存全部失效
     */
    public void invalidateModels() {
        clearModelCaches();
        publish(MSG_MODELS);
    }

    /**
     * 场景路由配置变更：路由决定智能体的模型降级链，智能体装配缓存全部失效
     */
    public void invalidateRoutes() {
        agentRuntime.invalidateAll();
        publish(MSG_ROUTES);
    }

    /**
     * 工具配置变更：智能体装配时已构造工具执行器，装配缓存全部失效
     */
    public void invalidateTools() {
        agentRuntime.invalidateAll();
        publish(MSG_TOOLS);
    }

    /**
     * 资源授权等影响智能体装配结果的变更：装配缓存全部失效
     */
    public void invalidateAgentRuntime() {
        agentRuntime.invalidateAll();
        publish(MSG_AGENT_RUNTIME);
    }

    /**
     * 单个智能体配置变更：只失效该智能体的装配缓存
     *
     * @param agentId 智能体ID
     */
    public void invalidateAgent(Long agentId) {
        if (agentId == null) {
            return;
        }
        agentRuntime.invalidate(agentId);
        publish(MSG_AGENT_PREFIX + agentId);
    }

    /**
     * MCP 服务配置变更：关闭旧连接并失效智能体装配缓存（多个服务逐个处理）
     *
     * @param serverIds MCP 服务ID
     */
    public void invalidateMcp(Long... serverIds) {
        if (serverIds == null) {
            return;
        }
        boolean changed = false;
        for (Long serverId : serverIds) {
            if (serverId == null) {
                continue;
            }
            mcpClientManager.invalidate(serverId);
            publish(MSG_MCP_PREFIX + serverId);
            changed = true;
        }
        if (changed) {
            agentRuntime.invalidateAll();
        }
    }

    /**
     * 处理一条缓存失效消息（本节点广播与接收端复用同一逻辑，幂等）
     */
    void apply(String message) {
        if (message == null || message.isBlank()) {
            return;
        }
        if (MSG_MODELS.equals(message)) {
            clearModelCaches();
            return;
        }
        if (MSG_ROUTES.equals(message) || MSG_TOOLS.equals(message) || MSG_AGENT_RUNTIME.equals(message)) {
            agentRuntime.invalidateAll();
            return;
        }
        if (message.startsWith(MSG_AGENT_PREFIX)) {
            Long agentId = parseId(message.substring(MSG_AGENT_PREFIX.length()));
            if (agentId != null) {
                agentRuntime.invalidate(agentId);
            }
            return;
        }
        if (message.startsWith(MSG_MCP_PREFIX)) {
            Long serverId = parseId(message.substring(MSG_MCP_PREFIX.length()));
            if (serverId != null) {
                mcpClientManager.invalidate(serverId);
                agentRuntime.invalidateAll();
            }
            return;
        }
        log.debug("忽略未知的 AI 缓存失效消息: {}", message);
    }

    @Override
    public void destroy() {
        if (topic != null && listenerId != null) {
            try {
                topic.removeListener(listenerId);
            } catch (Exception e) {
                log.warn("取消 AI 缓存失效广播订阅失败: {}", e.getMessage());
            }
        }
    }

    private void clearModelCaches() {
        chatModelFactory.evictAll();
        modelPriceCache.evictAll();
        modelResolver.evictAll();
        agentRuntime.invalidateAll();
    }

    private void publish(String message) {
        if (topic == null) {
            log.warn("AI 缓存失效广播尚未初始化，仅清理本节点缓存 message={}", message);
            return;
        }
        try {
            topic.publish(message);
        } catch (Exception e) {
            log.warn("AI 缓存失效广播失败，其他节点可能延迟感知 message={} reason={}", message, e.getMessage());
        }
    }

    private Long parseId(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

}
