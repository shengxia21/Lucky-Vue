package com.lucky.ai.cache;

import com.lucky.ai.agent.AgentRuntime;
import com.lucky.ai.mcp.McpClientManager;
import com.lucky.ai.model.AiModelResolver;
import com.lucky.ai.model.ModelPriceCache;
import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.ai.config.ConditionalOnAiEnabled;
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

    /**
     * 缓存失效消息类型
     * <p>
     * 无参数消息直接用类型名，带参数消息在类型名后追加 {@code :参数}，如 {@code AGENT:7}、{@code MCP:5}。
     */
    private enum MessageType {
        MODELS, ROUTES, TOOLS, AGENTS, AGENT, MCP
    }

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
        publish(MessageType.MODELS.name());
    }

    /**
     * 场景路由配置变更：路由决定智能体的模型降级链，智能体装配缓存全部失效
     */
    public void invalidateRoutes() {
        agentRuntime.invalidateAll();
        publish(MessageType.ROUTES.name());
    }

    /**
     * 工具配置变更：智能体装配时已构造工具执行器，装配缓存全部失效
     */
    public void invalidateTools() {
        agentRuntime.invalidateAll();
        publish(MessageType.TOOLS.name());
    }

    /**
     * 资源授权等影响智能体装配结果的变更：装配缓存全部失效
     */
    public void invalidateAgentRuntime() {
        agentRuntime.invalidateAll();
        publish(MessageType.AGENTS.name());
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
        publish(MessageType.AGENT.name() + ":" + agentId);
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
            publish(MessageType.MCP.name() + ":" + serverId);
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
        int separator = message.indexOf(':');
        String typeName = separator >= 0 ? message.substring(0, separator) : message;
        String argument = separator >= 0 ? message.substring(separator + 1) : null;
        MessageType type;
        try {
            type = MessageType.valueOf(typeName);
        } catch (IllegalArgumentException e) {
            log.debug("忽略未知的 AI 缓存失效消息: {}", message);
            return;
        }
        switch (type) {
            case MODELS -> clearModelCaches();
            case ROUTES, TOOLS, AGENTS -> agentRuntime.invalidateAll();
            case AGENT -> {
                Long agentId = parseId(argument);
                if (agentId != null) {
                    agentRuntime.invalidate(agentId);
                }
            }
            case MCP -> {
                Long serverId = parseId(argument);
                if (serverId != null) {
                    mcpClientManager.invalidate(serverId);
                    agentRuntime.invalidateAll();
                }
            }
        }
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
            // 本节点缓存已清理；其它节点依赖本地缓存 TTL 兜底，最迟一个 TTL 周期后生效
            log.warn("AI 缓存失效广播失败，其他节点将依赖本地缓存过期后生效 message={} reason={}",
                message, e.getMessage());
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
