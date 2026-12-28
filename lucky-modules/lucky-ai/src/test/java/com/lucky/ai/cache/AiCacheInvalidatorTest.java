package com.lucky.ai.cache;

import com.lucky.ai.agent.AgentRuntime;
import com.lucky.ai.mcp.McpClientManager;
import com.lucky.ai.model.AiModelResolver;
import com.lucky.ai.model.ModelPriceCache;
import com.lucky.common.ai.factory.ChatModelFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.redisson.api.listener.MessageListener;
import org.redisson.client.codec.StringCodec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * AI 配置缓存失效广播
 * <p>
 * 配置变更必须先清本节点缓存，再通过 Redis 发布订阅通知其他节点；
 * 接收端按消息类型幂等清理对应缓存，广播失败不能影响本节点已完成的清理与配置保存。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiCacheInvalidatorTest {

    @Mock
    private RedissonClient redissonClient;
    @Mock
    private RTopic topic;
    @Mock
    private ChatModelFactory chatModelFactory;
    @Mock
    private ModelPriceCache modelPriceCache;
    @Mock
    private AgentRuntime agentRuntime;
    @Mock
    private McpClientManager mcpClientManager;
    @Mock
    private AiModelResolver modelResolver;

    private AiCacheInvalidator invalidator;

    @BeforeEach
    void setUp() {
        lenient().when(redissonClient.getTopic(eq(AiCacheInvalidator.TOPIC), any(StringCodec.class)))
            .thenReturn(topic);
        lenient().when(topic.addListener(eq(String.class), any())).thenReturn(1);
        invalidator = new AiCacheInvalidator(redissonClient, chatModelFactory, modelPriceCache,
            agentRuntime, mcpClientManager, modelResolver);
        invalidator.init();
    }

    @Test
    @DisplayName("启动时订阅广播主题，销毁时取消监听")
    void subscribesAndRemovesListener() {
        verify(topic).addListener(eq(String.class), any(MessageListener.class));

        invalidator.destroy();

        verify(topic).removeListener(1);
    }

    @Test
    @DisplayName("模型/厂商/密钥变更：模型实例、计价、智能体装配缓存全部失效并广播")
    void invalidateModelsClearsAllModelRelatedCaches() {
        invalidator.invalidateModels();

        verify(chatModelFactory).evictAll();
        verify(modelPriceCache).evictAll();
        verify(modelResolver).evictAll();
        verify(agentRuntime).invalidateAll();
        verify(topic).publish("MODELS");
    }

    @Test
    @DisplayName("路由、工具与资源授权变更：智能体装配缓存失效并广播对应消息")
    void invalidateAgentRuntimeScopes() {
        invalidator.invalidateRoutes();
        invalidator.invalidateTools();
        invalidator.invalidateAgentRuntime();

        verify(agentRuntime, org.mockito.Mockito.times(3)).invalidateAll();
        verify(topic).publish("ROUTES");
        verify(topic).publish("TOOLS");
        verify(topic).publish("AGENTS");
    }

    @Test
    @DisplayName("智能体配置变更：只失效对应智能体并广播")
    void invalidateSingleAgent() {
        invalidator.invalidateAgent(7L);

        verify(agentRuntime).invalidate(7L);
        verify(topic).publish("AGENT:7");

        invalidator.invalidateAgent(null);
        verify(agentRuntime, org.mockito.Mockito.times(1)).invalidate(7L);
    }

    @Test
    @DisplayName("MCP 配置变更：关闭对应连接、整体失效智能体装配缓存并按服务广播")
    void invalidateMcpServers() {
        invalidator.invalidateMcp(5L, 6L);

        verify(mcpClientManager).invalidate(5L);
        verify(mcpClientManager).invalidate(6L);
        verify(agentRuntime).invalidateAll();
        verify(topic).publish("MCP:5");
        verify(topic).publish("MCP:6");
    }

    @Test
    @DisplayName("广播失败只记日志，本节点缓存已清理且不向调用方抛异常")
    void publishFailureDoesNotBreakLocalInvalidation() {
        doThrow(new RuntimeException("redis down")).when(topic).publish(any());

        assertThatCode(() -> invalidator.invalidateModels()).doesNotThrowAnyException();

        verify(chatModelFactory).evictAll();
        verify(modelPriceCache).evictAll();
        verify(agentRuntime).invalidateAll();
    }

    @Test
    @DisplayName("接收端按消息类型清理缓存：模型、路由、工具、单智能体、MCP")
    void appliesRemoteMessages() {
        invalidator.apply("MODELS");
        verify(chatModelFactory).evictAll();
        verify(modelPriceCache).evictAll();
        verify(modelResolver).evictAll();
        verify(agentRuntime).invalidateAll();

        invalidator.apply("ROUTES");
        invalidator.apply("TOOLS");
        invalidator.apply("AGENTS");
        verify(agentRuntime, org.mockito.Mockito.times(4)).invalidateAll();

        invalidator.apply("AGENT:9");
        verify(agentRuntime).invalidate(9L);

        invalidator.apply("MCP:3");
        verify(mcpClientManager).invalidate(3L);
        verify(agentRuntime, org.mockito.Mockito.times(5)).invalidateAll();
    }

    @Test
    @DisplayName("未知或非法消息直接忽略，不触碰任何缓存")
    void ignoresUnknownMessages() {
        invalidator.apply(null);
        invalidator.apply(" ");
        invalidator.apply("UNKNOWN");
        invalidator.apply("AGENT:abc");
        invalidator.apply("MCP:");

        verifyNoInteractions(chatModelFactory, modelPriceCache, agentRuntime, mcpClientManager);
        verify(topic, never()).publish(any());
    }

}
