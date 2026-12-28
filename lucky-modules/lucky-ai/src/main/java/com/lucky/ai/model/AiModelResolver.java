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
import java.util.Set;

/**
 * 模型配置解析器
 * <p>
 * 负责把数据库中的路由、模型、厂商、密钥组装成内核可用的 {@link ModelConfig} 降级链。
 * 任何一环缺失（厂商停用、无可用密钥等）都会跳过该模型，而不是让整个链路失败。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Service
@RequiredArgsConstructor
public class AiModelResolver {

    private final AiProviderMapper providerMapper;
    private final AiModelMapper modelMapper;
    private final AiApiKeyMapper apiKeyMapper;
    private final AiModelRouteMapper routeMapper;
    private final ResourceGrantChecker resourceGrantChecker;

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

        List<Long> modelIds = new ArrayList<>();
        modelIds.add(route.getPrimaryModelId());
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
        Set<Long> granted = resourceGrantChecker.filterAccessible(ResourceGrantType.MODEL, modelIds);
        boolean grantBlocked = granted.size() < new LinkedHashSet<>(modelIds).size();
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
     * 构建单个模型的运行时配置
     *
     * @param modelId 模型ID
     * @return 配置，模型或厂商不可用时返回 null
     */
    public ModelConfig buildConfig(Long modelId) {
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
        return new ModelConfig(
            model.getModelId(),
            provider.getProviderId(),
            provider.getProviderCode(),
            provider.getBaseUrl(),
            apiKey.getApiKey(),
            model.getModelKey(),
            model.getTemperature() == null ? null : model.getTemperature().doubleValue(),
            model.getMaxTokens(),
            null,
            false
        );
    }

}
