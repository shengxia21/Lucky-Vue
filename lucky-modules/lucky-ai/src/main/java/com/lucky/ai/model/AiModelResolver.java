package com.lucky.ai.model;

import com.lucky.ai.grant.ResourceGrantChecker;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.lucky.ai.domain.AiModel;
import com.lucky.ai.domain.AiModelRoute;
import com.lucky.ai.domain.AiProvider;
import com.lucky.ai.domain.AiApiKey;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiApiKeyMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.mapper.AiModelRouteMapper;
import com.lucky.ai.mapper.AiProviderMapper;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 模型配置解析器
 * <p>
 * 负责把数据库中的路由、模型、厂商、密钥组装成内核可用的 {@link ModelConfig} 降级链。
 * 任何一环缺失（厂商停用、无可用密钥等）都会跳过该模型，而不是让整个链路失败。
 * <p>
 * 模型配置按模型ID做短 TTL 缓存：单次对话里的路由解析、向量化、评测汇总会反复取同一模型配置，
 * 每次都查模型、厂商、密钥三张表没有意义；配置变更经缓存失效广播主动清理，TTL 只作兜底。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Service
@RequiredArgsConstructor
public class AiModelResolver {

    /**
     * 模型配置缓存有效期（毫秒）：配置变更会广播失效，这里兜底广播丢失的情况
     */
    private static final long CONFIG_CACHE_TTL_MILLIS = 60_000L;

    /**
     * 缓存条目上限，防止异常调用方传入大量无效ID撑爆内存
     */
    private static final int CACHE_LIMIT = 500;

    private final AiProviderMapper providerMapper;
    private final AiModelMapper modelMapper;
    private final AiApiKeyMapper apiKeyMapper;
    private final AiModelRouteMapper routeMapper;
    private final ResourceGrantChecker resourceGrantChecker;

    /**
     * 模型配置缓存，键为模型ID，值包含可能为空的配置结果（模型不可用同样缓存短 TTL）
     */
    private final Map<Long, CachedConfig> configCache = new ConcurrentHashMap<>();

    /**
     * 解析场景对应的模型降级链，按优先级从高到低
     *
     * @param scene 场景标识
     * @return 模型配置链
     */
    public List<ModelConfig> resolveChain(String scene) {
        AiModelRoute route = routeMapper.selectByScene(scene);
        if (route == null) {
            throw new ServiceException("场景未配置模型路由：" + scene);
        }

        // 主模型与备用模型可能重复配置同一个模型，去重后再组装，避免降级链重复尝试同一模型
        LinkedHashSet<Long> modelIds = new LinkedHashSet<>();
        if (route.getPrimaryModelId() != null) {
            modelIds.add(route.getPrimaryModelId());
        }
        if (StringUtils.isNotBlank(route.getFallbackModelIds())) {
            Arrays.stream(route.getFallbackModelIds().split(","))
                .map(String::trim)
                .filter(StringUtils::isNotBlank)
                .forEach(id -> {
                    try {
                        modelIds.add(Long.parseLong(id));
                    } catch (NumberFormatException e) {
                        log.warn("备用模型ID格式错误，已忽略：{}", id);
                    }
                });
        }

        List<ModelConfig> chain = new ArrayList<>(modelIds.size());
        // 资源授权在路由层生效：被授权的候选才进入降级链。
        // 只拦显式指定入口是不够的，否则用户换个场景走备用模型照样能用未授权的模型。
        Set<Long> granted = resourceGrantChecker.filterAccessible(ResourceGrantType.MODEL, List.copyOf(modelIds));
        boolean grantBlocked = granted.size() < modelIds.size();
        for (Long modelId : modelIds) {
            if (!granted.contains(modelId)) {
                log.debug("模型未授权给当前用户，跳过 modelId={} scene={}", modelId, scene);
                continue;
            }
            ModelConfig config = buildConfig(modelId);
            if (config != null) {
                chain.add(config);
            }
        }
        if (chain.isEmpty()) {
            // 区分「没配好」和「没授权」，否则运维会去查厂商和密钥，方向完全跑偏
            if (grantBlocked) {
                throw new ServiceException("当前账号未被授权使用该场景的模型，请联系管理员授权：" + scene);
            }
            throw new ServiceException("场景下没有可用模型，请检查模型、厂商与密钥状态：" + scene);
        }
        return chain;
    }

    /**
     * 构建指定模型的配置，未授权时返回 null
     * <p>
     * 用于「配置里指定了模型」这类入口（如智能体绑定模型）：
     * 未授权时返回 null，由调用方回退到已按授权过滤的场景路由，
     * 而不是直接报错，避免一个模型被限制就整条链路不可用。
     *
     * @param modelId 模型ID
     * @return 配置，未授权或不可用时返回 null
     */
    public ModelConfig buildGrantedConfig(Long modelId) {
        if (modelId == null) {
            return null;
        }
        if (!resourceGrantChecker.canAccess(ResourceGrantType.MODEL, modelId)) {
            log.debug("模型未授权给当前用户，跳过 modelId={}", modelId);
            return null;
        }
        return buildConfig(modelId);
    }

    /**
     * 构建单个模型的运行时配置（带短 TTL 缓存）
     *
     * @param modelId 模型ID
     * @return 配置，模型或厂商不可用时返回 null
     */
    public ModelConfig buildConfig(Long modelId) {
        if (modelId == null) {
            return null;
        }
        long now = currentTimeMillis();
        CachedConfig cached = configCache.get(modelId);
        if (cached != null && now < cached.expireAt()) {
            return cached.config();
        }
        ModelConfig config = loadConfig(modelId);
        if (configCache.size() >= CACHE_LIMIT) {
            configCache.clear();
        }
        configCache.put(modelId, new CachedConfig(config, now + CONFIG_CACHE_TTL_MILLIS));
        return config;
    }

    /**
     * 模型、厂商或密钥配置变更后清空本地配置缓存
     */
    public void evictAll() {
        configCache.clear();
    }

    /**
     * 当前时间戳，独立成方法便于测试模拟过期
     */
    protected long currentTimeMillis() {
        return System.currentTimeMillis();
    }

    /**
     * 从数据库组装单个模型的运行时配置
     */
    private ModelConfig loadConfig(Long modelId) {
        AiModel model = modelMapper.selectById(modelId);
        if (model == null || !SystemConstants.NORMAL.equals(model.getStatus())) {
            log.debug("模型不可用，跳过：{}", modelId);
            return null;
        }
        AiProvider provider = providerMapper.selectById(model.getProviderId());
        if (provider == null || !SystemConstants.NORMAL.equals(provider.getStatus())) {
            log.debug("厂商不可用，跳过模型：{}", modelId);
            return null;
        }
        AiApiKey apiKey = apiKeyMapper.selectEnabledByProviderId(provider.getProviderId());
        if (apiKey == null || StringUtils.isBlank(apiKey.getApiKey())) {
            log.debug("厂商未配置可用密钥，跳过模型：{}", modelId);
            return null;
        }
        return ModelConfig.of(
            model.getModelId(),
            provider.getProviderId(),
            provider.getProviderCode(),
            provider.getBaseUrl(),
            apiKey.getApiKey(),
            model.getModelKey(),
            model.getTemperature() == null ? null : model.getTemperature().doubleValue(),
            model.getMaxTokens()
        );
    }

    /**
     * 缓存的模型配置快照
     */
    private record CachedConfig(ModelConfig config, long expireAt) {
    }

}
