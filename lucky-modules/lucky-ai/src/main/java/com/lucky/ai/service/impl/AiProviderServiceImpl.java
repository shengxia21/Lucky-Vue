package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiProvider;
import com.lucky.ai.domain.bo.AiProviderBo;
import com.lucky.ai.domain.vo.AiProviderVo;
import com.lucky.ai.cache.AiCacheInvalidator;
import com.lucky.ai.mapper.AiApiKeyMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.mapper.AiProviderMapper;
import com.lucky.ai.service.IAiProviderService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;

/**
 * AI 厂商服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiProviderServiceImpl implements IAiProviderService {

    private final AiProviderMapper providerMapper;
    private final AiModelMapper modelMapper;
    private final AiApiKeyMapper apiKeyMapper;
    private final AiCacheInvalidator cacheInvalidator;

    @Override
    public PageResult<AiProviderVo> queryPage(AiProviderBo bo, PageQuery pageQuery) {
        Page<AiProviderVo> page = providerMapper.selectPageProviderList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiProviderVo> queryList() {
        return providerMapper.selectProviderList();
    }

    @Override
    public AiProviderVo queryById(Long providerId) {
        return providerMapper.selectVoById(providerId);
    }

    @Override
    public Boolean insert(AiProviderBo bo) {
        checkProviderCodeUnique(bo.getProviderCode(), null);
        AiProvider entity = MapstructUtils.convert(bo, AiProvider.class);
        return providerMapper.insert(entity) > 0;
    }

    @Override
    public Boolean update(AiProviderBo bo) {
        checkProviderCodeUnique(bo.getProviderCode(), bo.getProviderId());
        AiProvider entity = MapstructUtils.convert(bo, AiProvider.class);
        boolean ok = providerMapper.updateById(entity) > 0;
        if (ok) {
            cacheInvalidator.invalidateModels();
        }
        return ok;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteByIds(Long[] providerIds) {
        List<Long> ids = Arrays.asList(providerIds);
        if (modelMapper.countByProviderIds(ids) > 0) {
            throw new ServiceException("该厂商下仍有模型配置，无法删除");
        }
        // 厂商删除后其下密钥不再有意义，随厂商一并清理
        apiKeyMapper.deleteByProviderIds(ids);
        boolean ok = providerMapper.deleteByIds(ids) > 0;
        if (ok) {
            cacheInvalidator.invalidateModels();
        }
        return ok;
    }

    private void checkProviderCodeUnique(String code, Long excludeId) {
        if (providerMapper.countByProviderCode(code, excludeId) > 0) {
            throw new ServiceException("厂商编码已存在：" + code);
        }
    }

}
