package com.lucky.ai.service;

import com.lucky.ai.domain.AiModel;
import com.lucky.ai.domain.AiModelRoute;
import com.lucky.ai.domain.AiProvider;
import com.lucky.ai.domain.AiApiKey;
import com.lucky.ai.mapper.AiApiKeyMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.mapper.AiModelRouteMapper;
import com.lucky.ai.mapper.AiProviderMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 模型配置解析器
 * <p>
 * 负责把数据库中的路由、模型、厂商、密钥组装成内核可用的 {@link ModelConfig} 降级链。
 * 任何一环缺失（厂商停用、无可用密钥等）都会跳过该模型，而不是让整个链路失败。
 *
 * @author lucky
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiModelResolver {

    private final AiProviderMapper providerMapper;
    private final AiModelMapper modelMapper;
    private final AiApiKeyMapper apiKeyMapper;
    private final AiModelRouteMapper routeMapper;

    /**
     * 解析场景对应的模型降级链，按优先级从高到低
     *
     * @param scene 场景标识
     * @return 模型配置链
     */
    public List<ModelConfig> resolveChain(String scene) {
        AiModelRoute route = routeMapper.selectOne(new LambdaQueryWrapper<AiModelRoute>()
            .eq(AiModelRoute::getScene, scene)
            .eq(AiModelRoute::getStatus, "0")
            .last("limit 1"));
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
        for (Long modelId : modelIds) {
            ModelConfig config = buildConfig(modelId);
            if (config != null) {
                chain.add(config);
            }
        }
        if (chain.isEmpty()) {
            throw new ServiceException("场景下没有可用模型，请检查模型、厂商与密钥状态：" + scene);
        }
        return chain;
    }

    /**
     * 构建单个模型的运行时配置
     *
     * @param modelId 模型ID
     * @return 配置，模型或厂商不可用时返回 null
     */
    public ModelConfig buildConfig(Long modelId) {
        AiModel model = modelMapper.selectById(modelId);
        if (model == null || !"0".equals(model.getStatus())) {
            log.debug("模型不可用，跳过：{}", modelId);
            return null;
        }
        AiProvider provider = providerMapper.selectById(model.getProviderId());
        if (provider == null || !"0".equals(provider.getStatus())) {
            log.debug("厂商不可用，跳过模型：{}", modelId);
            return null;
        }
        AiApiKey apiKey = apiKeyMapper.selectOne(new LambdaQueryWrapper<AiApiKey>()
            .eq(AiApiKey::getProviderId, provider.getProviderId())
            .eq(AiApiKey::getStatus, "0")
            .orderByDesc(AiApiKey::getCreateTime)
            .last("limit 1"));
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
