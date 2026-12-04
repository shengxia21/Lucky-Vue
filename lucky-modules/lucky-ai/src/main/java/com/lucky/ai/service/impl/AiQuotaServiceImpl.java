package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiQuota;
import com.lucky.ai.domain.bo.AiQuotaBo;
import com.lucky.ai.domain.vo.AiQuotaVo;
import com.lucky.ai.enums.QuotaPeriod;
import com.lucky.ai.enums.QuotaSubjectType;
import com.lucky.ai.mapper.AiQuotaMapper;
import com.lucky.ai.quota.ModelPriceCache;
import com.lucky.ai.quota.QuotaUsage;
import com.lucky.ai.service.IAiQuotaService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * AI 配额服务实现
 * <p>
 * 设计要点：
 * 1. 校验按「用户 → 部门 → 全局」三层全部检查，任一超限即拒绝，避免下属透支部门额度；
 * 2. 周期采用懒重置，读取时发现过期就地清零，不依赖定时任务；
 * 3. 累加用 SQL 原子自增，并发下不会丢更新；
 * 4. 计价交给 {@link ModelPriceCache}，单价缓存的失效责任在模型配置变更方，不在本类。
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class AiQuotaServiceImpl implements IAiQuotaService {

    private final AiQuotaMapper quotaMapper;
    private final ModelPriceCache modelPriceCache;

    @Override
    public PageResult<AiQuotaVo> queryPage(AiQuotaBo bo, PageQuery pageQuery) {
        Page<AiQuotaVo> page = quotaMapper.selectPageQuotaList(pageQuery.build(), bo);
        page.getRecords().forEach(this::fillSubjectName);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public Boolean insert(AiQuotaBo bo) {
        QuotaSubjectType subjectType = QuotaSubjectType.ofNullable(bo.getSubjectType());
        if (subjectType == null) {
            throw new ServiceException("配额主体类型非法：" + bo.getSubjectType());
        }
        if (QuotaPeriod.ofNullable(bo.getPeriod()) == null) {
            throw new ServiceException("配额周期非法：" + bo.getPeriod());
        }
        if (subjectType == QuotaSubjectType.GLOBAL) {
            bo.setSubjectId(0L);
        } else if (bo.getSubjectId() == null) {
            throw new ServiceException("按部门或用户配置配额时必须指定主体ID");
        }
        AiQuota entity = MapstructUtils.convert(bo, AiQuota.class);
        entity.setResetTime(QuotaPeriod.ofNullable(bo.getPeriod()).nextResetTime(LocalDateTime.now()));
        entity.setUsedTokens(0L);
        entity.setUsedCost(BigDecimal.ZERO);
        return quotaMapper.insert(entity) > 0;
    }

    @Override
    public Boolean update(AiQuotaBo bo) {
        AiQuota entity = MapstructUtils.convert(bo, AiQuota.class);
        // 周期变更必须重算重置点：从「每月」改成「每日」后若沿用旧的月初时间，
        // 这个配额要到下个月才第一次清零，等于日限额一直不生效
        if (entity.getQuotaId() != null && entity.getPeriod() != null) {
            QuotaPeriod period = QuotaPeriod.ofNullable(entity.getPeriod());
            if (period == null) {
                throw new ServiceException("配额周期非法：" + entity.getPeriod());
            }
            AiQuota existing = quotaMapper.selectById(entity.getQuotaId());
            if (existing == null) {
                throw new ServiceException("配额不存在：" + entity.getQuotaId());
            }
            if (!period.is(existing.getPeriod())) {
                entity.setResetTime(period.nextResetTime(LocalDateTime.now()));
            }
        }
        return quotaMapper.updateById(entity) > 0;
    }

    @Override
    public Boolean deleteByIds(Long[] quotaIds) {
        return quotaMapper.deleteByIds(Arrays.asList(quotaIds)) > 0;
    }

    @Override
    public Boolean reset(Long quotaId) {
        AiQuota quota = quotaMapper.selectById(quotaId);
        if (quota == null) {
            throw new ServiceException("配额不存在：" + quotaId);
        }
        QuotaPeriod period = QuotaPeriod.ofNullable(quota.getPeriod());
        return quotaMapper.reset(quotaId,
            (period == null ? QuotaPeriod.MONTHLY : period).nextResetTime(LocalDateTime.now())) > 0;
    }

    @Override
    public void assertAvailable(Long userId, Long deptId) {
        List<AiQuota> quotas = matchQuotas(userId, deptId);
        for (AiQuota quota : quotas) {
            refreshIfExpired(quota);
            if (quota.getTokenLimit() != null && quota.getTokenLimit() > 0
                && quota.getUsedTokens() != null && quota.getUsedTokens() >= quota.getTokenLimit()) {
                throw new ServiceException("Token 配额已用完（" + describe(quota) + "），请联系管理员调整额度");
            }
            if (quota.getCostLimit() != null && quota.getCostLimit().signum() > 0
                && quota.getUsedCost() != null && quota.getUsedCost().compareTo(quota.getCostLimit()) >= 0) {
                throw new ServiceException("费用配额已用完（" + describe(quota) + "），请联系管理员调整额度");
            }
        }
    }

    @Override
    public void accumulate(QuotaUsage usage) {
        long totalTokens = usage.totalTokens();
        if (totalTokens <= 0) {
            return;
        }
        BigDecimal cost = modelPriceCache.cost(usage.modelId(), usage.promptTokens(), usage.completionTokens());
        List<AiQuota> quotas = matchQuotas(usage.userId(), usage.deptId());
        for (AiQuota quota : quotas) {
            try {
                quotaMapper.accumulate(quota.getQuotaId(), totalTokens, cost);
            } catch (Exception e) {
                log.error("配额累加失败 quotaId={}", quota.getQuotaId(), e);
            }
        }
    }

    // ------------------------------------------------------------------ 私有方法

    /**
     * 匹配命中的配额，顺序为「用户 → 部门 → 全局」
     */
    private List<AiQuota> matchQuotas(Long userId, Long deptId) {
        List<AiQuota> result = new ArrayList<>(3);
        if (userId != null) {
            result.addAll(quotaMapper.selectEnabledBySubject(QuotaSubjectType.USER.getCode(), userId));
        }
        if (deptId != null) {
            result.addAll(quotaMapper.selectEnabledBySubject(QuotaSubjectType.DEPT.getCode(), deptId));
        }
        result.addAll(quotaMapper.selectEnabledBySubject(QuotaSubjectType.GLOBAL.getCode(), 0L));
        return result;
    }

    /**
     * 过期即清零，把重置点推到下个周期
     */
    private void refreshIfExpired(AiQuota quota) {
        LocalDateTime now = LocalDateTime.now();
        if (quota.getResetTime() != null && quota.getResetTime().isAfter(now)) {
            return;
        }
        QuotaPeriod period = QuotaPeriod.ofNullable(quota.getPeriod());
        LocalDateTime next = (period == null ? QuotaPeriod.MONTHLY : period).nextResetTime(now);
        quotaMapper.reset(quota.getQuotaId(), next);
        quota.setUsedTokens(0L);
        quota.setUsedCost(BigDecimal.ZERO);
        quota.setResetTime(next);
    }

    private String describe(AiQuota quota) {
        QuotaSubjectType type = QuotaSubjectType.ofNullable(quota.getSubjectType());
        String label = type == null ? quota.getSubjectType() : type.getLabel();
        return label + " / 主体 " + quota.getSubjectId();
    }

    /**
     * 填充主体名称，仅全局配额可直接给出名称
     * <p>
     * 部门与用户名称在系统模块，AI 模块不反向依赖，页面用「类型 + ID」展示即可。
     */
    private void fillSubjectName(AiQuotaVo vo) {
        if (QuotaSubjectType.GLOBAL.is(vo.getSubjectType())) {
            vo.setSubjectName("全局");
        }
    }

}
