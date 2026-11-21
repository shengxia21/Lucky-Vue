package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiApiKey;
import com.lucky.ai.domain.bo.AiApiKeyBo;
import com.lucky.ai.domain.vo.AiApiKeyVo;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.util.Collection;
import java.util.List;

/**
 * AI 密钥数据层
 *
 * @author lucky
 */
public interface AiApiKeyMapper extends BaseMapperPlus<AiApiKey, AiApiKeyVo> {

    /**
     * 分页查询密钥列表
     * <p>
     * 返回 VO 时仍带出密钥明文（{@code apiKey}），由服务层脱敏后清空再响应。
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return 密钥分页数据
     */
    default Page<AiApiKeyVo> selectPageKeyList(Page<AiApiKey> page, AiApiKeyBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiApiKey.class)
            .likeIfText(AiApiKey::getKeyName, bo.getKeyName())
            .eqIfPresent(AiApiKey::getProviderId, bo.getProviderId())
            .orderByDesc(AiApiKey::getCreateTime)
            .build());
    }

    /**
     * 查询启用中的密钥列表
     *
     * @param providerId 厂商ID，为空时查询全部
     * @return 密钥列表
     */
    default List<AiApiKeyVo> selectKeyList(Long providerId) {
        return this.selectVoList(QueryBuilder.lambda(AiApiKey.class)
            .eq(AiApiKey::getStatus, SystemConstants.NORMAL)
            .eqIfPresent(AiApiKey::getProviderId, providerId)
            .build());
    }

    /**
     * 查询厂商下最新可用的一条密钥，供模型调用链使用
     *
     * @param providerId 厂商ID
     * @return 可用密钥，没有时返回 null
     */
    default AiApiKey selectEnabledByProviderId(Long providerId) {
        return this.selectOne(QueryBuilder.lambda(AiApiKey.class)
            .eq(AiApiKey::getProviderId, providerId)
            .eq(AiApiKey::getStatus, SystemConstants.NORMAL)
            .orderByDesc(AiApiKey::getCreateTime)
            .last("limit 1")
            .build());
    }

    /**
     * 按厂商批量删除密钥
     *
     * @param providerIds 厂商ID集合
     * @return 删除条数
     */
    default int deleteByProviderIds(Collection<Long> providerIds) {
        return this.delete(QueryBuilder.lambda(AiApiKey.class)
            .in(AiApiKey::getProviderId, providerIds)
            .build());
    }

}
