package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiProvider;
import com.lucky.ai.domain.bo.AiProviderBo;
import com.lucky.ai.domain.vo.AiProviderVo;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AI 厂商数据层
 *
 * @author lucky
 */
public interface AiProviderMapper extends BaseMapperPlus<AiProvider, AiProviderVo> {

    /**
     * 分页查询厂商列表
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return 厂商分页数据
     */
    default Page<AiProviderVo> selectPageProviderList(Page<AiProvider> page, AiProviderBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiProvider.class)
            .likeIfText(AiProvider::getProviderName, bo.getProviderName())
            .eqIfText(AiProvider::getProviderCode, bo.getProviderCode())
            .eqIfText(AiProvider::getStatus, bo.getStatus())
            .orderByAsc(AiProvider::getSortOrder)
            .build());
    }

    /**
     * 查询启用中的厂商列表
     *
     * @return 厂商列表
     */
    default List<AiProviderVo> selectProviderList() {
        return this.selectVoList(QueryBuilder.lambda(AiProvider.class)
            .eq(AiProvider::getStatus, SystemConstants.NORMAL)
            .orderByAsc(AiProvider::getSortOrder)
            .build());
    }

    /**
     * 统计厂商编码占用数量
     *
     * @param providerCode 厂商编码
     * @param excludeId    需排除的厂商ID，新增时传 null
     * @return 占用数量
     */
    default long countByProviderCode(String providerCode, Long excludeId) {
        return this.selectCount(QueryBuilder.lambda(AiProvider.class)
            .eq(AiProvider::getProviderCode, providerCode)
            .ne(excludeId != null, AiProvider::getProviderId, excludeId)
            .build());
    }

    /**
     * 查询指定厂商的ID与名称映射，用于列表回填名称
     * <p>
     * 按当前页出现的厂商ID取名称，不做全表扫描。
     *
     * @param providerIds 厂商ID集合
     * @return 厂商名称映射，入参为空时返回空映射
     */
    default Map<Long, String> selectProviderNameMap(Collection<Long> providerIds) {
        if (providerIds == null || providerIds.isEmpty()) {
            return Map.of();
        }
        return this.selectList(QueryBuilder.lambda(AiProvider.class)
                .select(AiProvider::getProviderId, AiProvider::getProviderName)
                .in(AiProvider::getProviderId, providerIds)
                .build())
            .stream()
            .collect(Collectors.toMap(AiProvider::getProviderId, AiProvider::getProviderName, (a, b) -> a));
    }

}
