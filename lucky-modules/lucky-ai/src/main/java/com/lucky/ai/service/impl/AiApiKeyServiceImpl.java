package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiApiKey;
import com.lucky.ai.domain.bo.AiApiKeyBo;
import com.lucky.ai.domain.vo.AiApiKeyVo;
import com.lucky.ai.cache.AiCacheInvalidator;
import com.lucky.ai.mapper.AiApiKeyMapper;
import com.lucky.ai.mapper.AiProviderMapper;
import com.lucky.ai.service.IAiApiKeyService;
import com.lucky.ai.support.RowFillers;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * AI 密钥服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiApiKeyServiceImpl implements IAiApiKeyService {

    private final AiApiKeyMapper apiKeyMapper;
    private final AiProviderMapper providerMapper;
    private final AiCacheInvalidator cacheInvalidator;

    @Override
    public PageResult<AiApiKeyVo> queryPage(AiApiKeyBo bo, PageQuery pageQuery) {
        Page<AiApiKeyVo> page = apiKeyMapper.selectPageKeyList(pageQuery.build(), bo);
        fillProviderName(page.getRecords());
        page.getRecords().forEach(this::maskKey);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiApiKeyVo> queryList(Long providerId) {
        List<AiApiKeyVo> list = apiKeyMapper.selectKeyList(providerId);
        list.forEach(this::maskKey);
        return list;
    }

    @Override
    public Boolean insert(AiApiKeyBo bo) {
        if (StringUtils.isBlank(bo.getApiKey())) {
            throw new ServiceException("密钥不能为空");
        }
        AiApiKey entity = MapstructUtils.convert(bo, AiApiKey.class);
        boolean ok = apiKeyMapper.insert(entity) > 0;
        if (ok) {
            cacheInvalidator.invalidateModels();
        }
        return ok;
    }

    @Override
    public Boolean update(AiApiKeyBo bo) {
        AiApiKey entity = MapstructUtils.convert(bo, AiApiKey.class);
        if (StringUtils.isBlank(bo.getApiKey())) {
            entity.setApiKey(null);
        }
        boolean ok = apiKeyMapper.updateById(entity) > 0;
        if (ok) {
            cacheInvalidator.invalidateModels();
        }
        return ok;
    }

    @Override
    public Boolean deleteByIds(Long[] keyIds) {
        boolean ok = apiKeyMapper.deleteByIds(Arrays.asList(keyIds)) > 0;
        if (ok) {
            cacheInvalidator.invalidateModels();
        }
        return ok;
    }

    private void fillProviderName(List<AiApiKeyVo> list) {
        RowFillers.fillNames(list, AiApiKeyVo::getProviderId, AiApiKeyVo::setProviderName,
            () -> providerMapper.selectProviderNameMap(RowFillers.distinctIds(list, AiApiKeyVo::getProviderId)));
    }

    /**
     * 计算脱敏值并清空明文，保证响应里不残留密钥
     */
    private void maskKey(AiApiKeyVo vo) {
        vo.setMaskedKey(mask(vo.getApiKey()));
        vo.setApiKey(null);
    }

    private String mask(String key) {
        if (StringUtils.isBlank(key)) {
            return "";
        }
        if (key.length() <= 8) {
            return "****";
        }
        return key.substring(0, 4) + "****" + key.substring(key.length() - 4);
    }

}
