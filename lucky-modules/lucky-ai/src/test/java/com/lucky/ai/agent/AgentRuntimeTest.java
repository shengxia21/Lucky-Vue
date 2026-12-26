package com.lucky.ai.agent;

import com.lucky.ai.domain.AiAgent;
import com.lucky.ai.support.AiModelResolver;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.core.exception.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * 智能体模型降级链解析
 * <p>
 * 智能体指定模型时以指定模型为主模型并追加场景路由中的备用模型；
 * 未指定模型或指定模型不可用时退回场景路由的整条降级链。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AgentRuntimeTest {

    @Mock
    private AiModelResolver modelResolver;

    @Test
    @DisplayName("指定模型可用：主模型在前并追加场景路由备用模型，与主模型重复的条目被去掉")
    void buildsChainWithExplicitModelAndRouteFallbacks() {
        ModelConfig explicit = config(1L, "explicit");
        ModelConfig backup = config(2L, "backup");
        when(modelResolver.buildGrantedConfig(1L)).thenReturn(explicit);
        when(modelResolver.resolveChain("chat")).thenReturn(List.of(explicit, backup));

        List<ModelConfig> chain = runtime().resolveModelChain(agent(1L, "chat"));

        assertThat(chain).containsExactly(explicit, backup);
    }

    @Test
    @DisplayName("指定模型可用但场景未配置路由：仅使用指定模型，不报错")
    void keepsExplicitModelWhenSceneRouteMissing() {
        ModelConfig explicit = config(1L, "explicit");
        when(modelResolver.buildGrantedConfig(1L)).thenReturn(explicit);
        when(modelResolver.resolveChain("chat")).thenThrow(new ServiceException("场景未配置模型路由：chat"));

        List<ModelConfig> chain = runtime().resolveModelChain(agent(1L, "chat"));

        assertThat(chain).containsExactly(explicit);
    }

    @Test
    @DisplayName("指定模型不可用或未授权：回退到按授权过滤后的场景路由降级链")
    void fallsBackToSceneRouteWhenExplicitModelUnavailable() {
        ModelConfig routePrimary = config(2L, "route-primary");
        ModelConfig routeBackup = config(3L, "route-backup");
        when(modelResolver.buildGrantedConfig(1L)).thenReturn(null);
        when(modelResolver.resolveChain("chat")).thenReturn(List.of(routePrimary, routeBackup));

        List<ModelConfig> chain = runtime().resolveModelChain(agent(1L, "chat"));

        assertThat(chain).containsExactly(routePrimary, routeBackup);
    }

    @Test
    @DisplayName("未指定模型：直接使用场景路由的整条降级链")
    void usesSceneRouteChainWhenNoExplicitModel() {
        ModelConfig routePrimary = config(2L, "route-primary");
        ModelConfig routeBackup = config(3L, "route-backup");
        when(modelResolver.resolveChain("chat")).thenReturn(List.of(routePrimary, routeBackup));

        List<ModelConfig> chain = runtime().resolveModelChain(agent(null, null));

        assertThat(chain).containsExactly(routePrimary, routeBackup);
    }

    @Test
    @DisplayName("场景没有任何可用模型时抛出明确业务异常")
    void throwsWhenNoModelAvailable() {
        when(modelResolver.resolveChain("chat")).thenReturn(List.of());

        assertThatThrownBy(() -> runtime().resolveModelChain(agent(null, null)))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("没有可用模型");
    }

    private AgentRuntime runtime() {
        return new AgentRuntime(modelResolver, null, null, null, null, null, null);
    }

    private static AiAgent agent(Long modelId, String scene) {
        AiAgent agent = new AiAgent();
        agent.setAgentId(7L);
        agent.setAgentCode("order-assistant");
        agent.setModelId(modelId);
        agent.setScene(scene);
        return agent;
    }

    private static ModelConfig config(Long modelId, String modelKey) {
        return new ModelConfig(modelId, 2L, "openai", "https://api.example.com/v1", "sk-test",
            modelKey, null, null, Duration.ofSeconds(30), false);
    }

}
