package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiQuota;
import com.lucky.ai.domain.bo.AiQuotaBo;
import com.lucky.ai.domain.vo.AiQuotaVo;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 配额数据层
 *
 * @author lucky
 */
public interface AiQuotaMapper extends BaseMapperPlus<AiQuota, AiQuotaVo> {

    /**
     * 分页查询配额列表
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return 配额分页数据
     */
    default Page<AiQuotaVo> selectPageQuotaList(Page<AiQuota> page, AiQuotaBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiQuota.class)
            .eqIfText(AiQuota::getSubjectType, bo.getSubjectType())
            .eqIfPresent(AiQuota::getSubjectId, bo.getSubjectId())
            .eqIfText(AiQuota::getPeriod, bo.getPeriod())
            .eqIfText(AiQuota::getStatus, bo.getStatus())
            .orderByAsc(AiQuota::getSubjectType)
            .build());
    }

    /**
     * 查询某主体下启用中的配额，一个主体在单个周期内最多一条
     *
     * @param subjectType 主体类型（global/dept/user）
     * @param subjectId   主体ID，全局传0
     * @return 配额列表，未配置时返回空集合
     */
    default List<AiQuota> selectEnabledBySubject(String subjectType, Long subjectId) {
        return this.selectList(QueryBuilder.lambda(AiQuota.class)
            .eq(AiQuota::getSubjectType, subjectType)
            .eq(AiQuota::getSubjectId, subjectId)
            .eq(AiQuota::getStatus, SystemConstants.NORMAL)
            .build());
    }

    /**
     * 原子累加用量
     * <p>
     * 用 SQL 自增而不是「查出来加完再写回」，避免并发调用时丢更新。
     *
     * @param quotaId 配额ID
     * @param tokens  本次消耗的 Token 数
     * @param cost    本次消耗的金额（元）
     * @return 影响行数
     */
    default int accumulate(Long quotaId, long tokens, BigDecimal cost) {
        return this.lambda()
            .eq(AiQuota::getQuotaId, quotaId)
            .setIncrBy(AiQuota::getUsedTokens, tokens)
            .setIncrBy(AiQuota::getUsedCost, cost)
            .set(AiQuota::getUpdateTime, LocalDateTime.now())
            .updateCount();
    }

    /**
     * 清零已用量并推后重置时间
     *
     * @param quotaId   配额ID
     * @param resetTime 下次重置时间
     * @return 影响行数
     */
    default int reset(Long quotaId, LocalDateTime resetTime) {
        return this.lambda()
            .eq(AiQuota::getQuotaId, quotaId)
            .set(AiQuota::getUsedTokens, 0L)
            .set(AiQuota::getUsedCost, BigDecimal.ZERO)
            .set(AiQuota::getResetTime, resetTime)
            .set(AiQuota::getUpdateTime, LocalDateTime.now())
            .updateCount();
    }

}
