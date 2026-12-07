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
import com.lucky.system.api.DeptService;
import com.lucky.system.api.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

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
    private final DeptService deptService;
    private final UserService userService;

    /**
     * 分页查询配额列表
     * <p>
     * 全局配额不受数据权限限制且排在列表最前，部门/用户配额仍按角色数据范围过滤。
     * 两部分分开查询再按页合并：全局行数量少且位置固定，合并后的起始偏移不再是页大小的整数倍，
     * 因此数据范围内的部分用显式 LIMIT 取，总数取两部分之和，保证分页与列表一致。
     */
    @Override
    public PageResult<AiQuotaVo> queryPage(AiQuotaBo bo, PageQuery pageQuery) {
        Page<AiQuotaVo> page = pageQuery.build();
        long pageSize = page.getSize();
        long offset = Math.max(0, page.offset());

        List<AiQuotaVo> globals = quotaMapper.selectGlobalQuotaList(bo);
        long scopedTotal = quotaMapper.countScopedQuotaList(bo);
        long total = scopedTotal + globals.size();

        List<AiQuotaVo> rows = new ArrayList<>();
        int globalFrom = (int) Math.min(offset, globals.size());
        int globalTo = (int) Math.min(offset + pageSize, globals.size());
        rows.addAll(globals.subList(globalFrom, globalTo));

        long scopedOffset = Math.max(0, offset - globals.size());
        long scopedLimit = pageSize - rows.size();
        if (scopedLimit > 0 && scopedOffset < scopedTotal) {
            rows.addAll(quotaMapper.selectScopedQuotaList(bo, scopedOffset, scopedLimit));
        }
        fillSubjectName(rows);
        return PageResult.build(rows, total);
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
     * <p>
     * 全局层始终参与：用户与部门取不到时（后台任务、未绑定身份的调用）至少命中全局配额，
     * 保证所有 AI 调用都被同一份额度约束。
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
     * 回填主体名称
     * <p>
     * 名称要随行返回，不能留给页面拿系统接口的部门树、用户列表去拼：
     * 账号没有 system:user 权限，或数据范围覆盖不到该主体时，「主体名称」这一列就只剩 ID。
     * 系统模块只经 {@code lucky-api} 暴露按ID批量取名，AI 模块不反向依赖它的实现。
     * 主体已删除时取不到名称，保留为空，由页面回退显示 ID。
     */
    private void fillSubjectName(List<AiQuotaVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Set<Long> deptIds = subjectIds(list, QuotaSubjectType.DEPT);
        Set<Long> userIds = subjectIds(list, QuotaSubjectType.USER);
        Map<Long, String> deptNames = deptIds.isEmpty() ? Map.of() : deptService.selectDeptNamesByIds(deptIds);
        Map<Long, String> userNames = userIds.isEmpty() ? Map.of() : userService.selectUserNicksByIds(userIds);
        for (AiQuotaVo vo : list) {
            if (vo.getSubjectId() == null) {
                continue;
            }
            if (QuotaSubjectType.GLOBAL.is(vo.getSubjectType())) {
                vo.setSubjectName("全局");
            } else if (QuotaSubjectType.DEPT.is(vo.getSubjectType())) {
                vo.setSubjectName(deptNames.get(vo.getSubjectId()));
            } else if (QuotaSubjectType.USER.is(vo.getSubjectType())) {
                vo.setSubjectName(userNames.get(vo.getSubjectId()));
            }
        }
    }

    /**
     * 收集某一类型的主体ID，当前页同一主体可能有日、月两条配额，先去重再查
     */
    private Set<Long> subjectIds(List<AiQuotaVo> list, QuotaSubjectType type) {
        return list.stream()
            .filter(vo -> type.is(vo.getSubjectType()) && vo.getSubjectId() != null)
            .map(AiQuotaVo::getSubjectId)
            .collect(Collectors.toSet());
    }

}
