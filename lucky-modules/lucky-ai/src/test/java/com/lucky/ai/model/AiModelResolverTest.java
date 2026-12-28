package com.lucky.ai.model;

import com.lucky.ai.grant.ResourceGrantChecker;

import com.lucky.ai.domain.AiApiKey;
import com.lucky.ai.domain.AiModel;
import com.lucky.ai.domain.AiModelRoute;
import com.lucky.ai.domain.AiProvider;
import com.lucky.ai.mapper.AiApiKeyMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.mapper.AiModelRouteMapper;
import com.lucky.ai.mapper.AiProviderMapper;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.core.exception.ServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 模型路由解析测试
 * <p>
 * 覆盖降级链组装、不可用模型跳过、异常场景。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiModelResolverTest {

    @Mock
    private AiProviderMapper providerMapper;
    @Mock
    private AiModelMapper modelMapper;
    @Mock
    private AiApiKeyMapper apiKeyMapper;
    @Mock
    private AiModelRouteMapper routeMapper;
    @Mock
    private ResourceGrantChecker resourceGrantChecker;

    @InjectMocks
    private AiModelResolver resolver;

    /**
     * 默认放行全部模型，单个用例再按需收窄
     */
    @BeforeEach
    void grantAllModels() {
        lenient().when(resourceGrantChecker.filterAccessible(any(), anyCollection())).thenAnswer(invocation -> {
            Collection<Long> ids = invocation.getArgument(1);
            return new HashSet<>(ids);
        });
    }

    @Test
    @DisplayName("应按主模型、备用模型顺序组装降级链")
    void shouldBuildFallbackChainInOrder() {
        AiModelRoute route = new AiModelRoute();
        route.setPrimaryModelId(1L);
        route.setFallbackModelIds("2,3");
        route.setStatus("0");
        when(routeMapper.selectByScene(anyString())).thenReturn(route);

        mockModel(1L, "deepseek-flash");
        mockModel(2L, "qwen3.8-flash");
        mockModel(3L, "glm-5.3");
        when(providerMapper.selectById(any())).thenReturn(enabledProvider());
        when(apiKeyMapper.selectEnabledByProviderId(anyLong())).thenReturn(validKey());

        List<ModelConfig> chain = resolver.resolveChain("chat");

        assertThat(chain).hasSize(3);
        assertThat(chain.get(0).modelKey()).isEqualTo("deepseek-flash");
        assertThat(chain.get(1).modelKey()).isEqualTo("qwen3.8-flash");
        assertThat(chain.get(2).modelKey()).isEqualTo("glm-5.3");
    }

    @Test
    @DisplayName("停用的模型应被跳过，不影响其余链路")
    void shouldSkipDisabledModel() {
        AiModelRoute route = new AiModelRoute();
        route.setPrimaryModelId(1L);
        route.setFallbackModelIds("2");
        route.setStatus("0");
        when(routeMapper.selectByScene(anyString())).thenReturn(route);

        AiModel disabled = model(1L, "deepseek-flash");
        disabled.setStatus("1");
        when(modelMapper.selectById(1L)).thenReturn(disabled);
        mockModel(2L, "qwen3.8-flash");
        when(providerMapper.selectById(any())).thenReturn(enabledProvider());
        when(apiKeyMapper.selectEnabledByProviderId(anyLong())).thenReturn(validKey());

        List<ModelConfig> chain = resolver.resolveChain("chat");

        assertThat(chain).hasSize(1);
        assertThat(chain.get(0).modelKey()).isEqualTo("qwen3.8-flash");
    }

    @Test
    @DisplayName("未授权的模型应被跳过，其余模型仍可用")
    void shouldSkipGrantRestrictedModel() {
        AiModelRoute route = new AiModelRoute();
        route.setPrimaryModelId(1L);
        route.setFallbackModelIds("2");
        route.setStatus("0");
        when(routeMapper.selectByScene(anyString())).thenReturn(route);
        when(resourceGrantChecker.filterAccessible(any(), anyCollection())).thenReturn(Set.of(2L));

        mockModel(2L, "qwen3.8-flash");
        when(providerMapper.selectById(any())).thenReturn(enabledProvider());
        when(apiKeyMapper.selectEnabledByProviderId(anyLong())).thenReturn(validKey());

        List<ModelConfig> chain = resolver.resolveChain("chat");

        assertThat(chain).hasSize(1);
        assertThat(chain.get(0).modelId()).isEqualTo(2L);
    }

    @Test
    @DisplayName("整条链路都未授权时应提示授权问题而不是配置问题")
    void shouldExplainGrantBlockedChain() {
        AiModelRoute route = new AiModelRoute();
        route.setPrimaryModelId(1L);
        route.setStatus("0");
        when(routeMapper.selectByScene(anyString())).thenReturn(route);
        when(resourceGrantChecker.filterAccessible(any(), anyCollection())).thenReturn(Set.of());

        assertThatThrownBy(() -> resolver.resolveChain("chat"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("未被授权");
    }

    @Test
    @DisplayName("场景未配置路由时应抛出明确异常")
    void shouldThrowWhenRouteMissing() {
        when(routeMapper.selectByScene(anyString())).thenReturn(null);

        assertThatThrownBy(() -> resolver.resolveChain("unknown"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("未配置模型路由");
    }

    @Test
    @DisplayName("链路中没有任何可用模型时应抛出异常")
    void shouldThrowWhenNoModelAvailable() {
        AiModelRoute route = new AiModelRoute();
        route.setPrimaryModelId(1L);
        route.setStatus("0");
        when(routeMapper.selectByScene(anyString())).thenReturn(route);
        when(modelMapper.selectById(1L)).thenReturn(null);

        assertThatThrownBy(() -> resolver.resolveChain("chat"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("没有可用模型");
    }

    @Test
    @DisplayName("主模型与备用模型重复配置同一个模型时去重，降级链不重复尝试")
    void deduplicatesModelIdsInChain() {
        AiModelRoute route = new AiModelRoute();
        route.setPrimaryModelId(1L);
        route.setFallbackModelIds("1,2,1");
        route.setStatus("0");
        when(routeMapper.selectByScene(anyString())).thenReturn(route);
        mockModel(1L, "deepseek-flash");
        mockModel(2L, "qwen3.8-flash");
        when(providerMapper.selectById(any())).thenReturn(enabledProvider());
        when(apiKeyMapper.selectEnabledByProviderId(anyLong())).thenReturn(validKey());

        List<ModelConfig> chain = resolver.resolveChain("chat");

        assertThat(chain).extracting(ModelConfig::modelId).containsExactly(1L, 2L);
    }

    @Test
    @DisplayName("模型配置短缓存：重复解析只查一次库，清空缓存后重新加载")
    void cachesModelConfigUntilEvicted() {
        when(modelMapper.selectById(1L)).thenReturn(model(1L, "deepseek-flash"));
        when(providerMapper.selectById(any())).thenReturn(enabledProvider());
        when(apiKeyMapper.selectEnabledByProviderId(anyLong())).thenReturn(validKey());

        ModelConfig first = resolver.buildConfig(1L);
        ModelConfig second = resolver.buildConfig(1L);

        assertThat(second).isSameAs(first);
        verify(modelMapper, times(1)).selectById(1L);
        verify(apiKeyMapper, times(1)).selectEnabledByProviderId(10L);

        resolver.evictAll();
        resolver.buildConfig(1L);

        verify(modelMapper, times(2)).selectById(1L);
    }

    @Test
    @DisplayName("模型配置缓存过期后重新查库")
    void reloadsModelConfigAfterTtlExpires() {
        AtomicLong clock = new AtomicLong(1_000L);
        AiModelResolver expiring = new AiModelResolver(providerMapper, modelMapper, apiKeyMapper, routeMapper,
            resourceGrantChecker) {
            @Override
            protected long currentTimeMillis() {
                return clock.get();
            }
        };
        when(modelMapper.selectById(1L)).thenReturn(model(1L, "deepseek-flash"));
        when(providerMapper.selectById(any())).thenReturn(enabledProvider());
        when(apiKeyMapper.selectEnabledByProviderId(anyLong())).thenReturn(validKey());

        expiring.buildConfig(1L);
        clock.addAndGet(60_001L);
        expiring.buildConfig(1L);

        verify(modelMapper, times(2)).selectById(1L);
    }

    private void mockModel(Long modelId, String modelKey) {
        when(modelMapper.selectById(modelId)).thenReturn(model(modelId, modelKey));
    }

    private AiModel model(Long modelId, String modelKey) {
        AiModel model = new AiModel();
        model.setModelId(modelId);
        model.setProviderId(10L);
        model.setModelKey(modelKey);
        model.setStatus("0");
        model.setTemperature(new BigDecimal("0.70"));
        model.setMaxTokens(4096);
        return model;
    }

    private AiProvider enabledProvider() {
        AiProvider provider = new AiProvider();
        provider.setProviderId(10L);
        provider.setProviderCode("deepseek");
        provider.setBaseUrl("https://api.deepseek.com/v1");
        provider.setStatus("0");
        return provider;
    }

    private AiApiKey validKey() {
        AiApiKey key = new AiApiKey();
        key.setProviderId(10L);
        key.setApiKey("sk-test");
        key.setStatus("0");
        return key;
    }

}
