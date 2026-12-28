package com.lucky.ai.service.impl;

import com.lucky.common.ai.exception.AiCallRejectedException;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiQuota;
import com.lucky.ai.domain.bo.AiQuotaBo;
import com.lucky.ai.domain.vo.AiQuotaVo;
import com.lucky.ai.enums.QuotaPeriod;
import com.lucky.ai.enums.QuotaSubjectType;
import com.lucky.ai.mapper.AiQuotaMapper;
import com.lucky.ai.model.ModelPriceCache;
import com.lucky.ai.config.QuotaProperties;
import com.lucky.ai.domain.model.QuotaUsage;
import com.lucky.ai.quota.QuotaUsageStore;
import com.lucky.ai.quota.RedisQuotaUsageStore;
import com.lucky.ai.service.IAiQuotaService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.system.api.DeptService;
import com.lucky.system.api.UserService;
import com.lucky.ai.config.ConditionalOnAiEnabled;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * AI 配额服务实现
 * <p>
 * 设计要点：
 * 1. 校验按「用户 → 部门 → 全局」三层全部检查，任一超限即拒绝，避免下属透支部门额度；
 * 2. 周期采用懒重置，读取时发现过期就地清零，不依赖定时任务；
 * 3. 调用前在实时存储中原子预扣估算用量，成功后按实际用量结算差额，
 *    并发突发不会同时穿过额度上限；配额匹配结果做短 TTL 缓存，配额变更与周期切换时失效；
 * 4. 累加用 SQL 原子自增，并发下不会丢更新；
 * 5. 计价交给 {@link ModelPriceCache}，单价缓存的失效责任在模型配置变更方，不在本类。
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiQuotaServiceImpl implements IAiQuotaService {

    private static final int CACHE_LIMIT = 500;

    /**
     * 全局配额回填展示的主体名称
     */
    private static final String GLOBAL_SUBJECT_NAME = "全局";

    private final AiQuotaMapper quotaMapper;
    private final ModelPriceCache modelPriceCache;
    private final DeptService deptService;
    private final UserService userService;
    private final QuotaUsageStore quotaUsageStore;
    private final QuotaProperties quotaProperties;

    /**
     * 配额匹配结果缓存：key 为「用户ID:部门ID」，短 TTL，配额变更与周期切换时清除
     */
    private final Map<String, CachedQuotas> quotaCache = new ConcurrentHashMap<>();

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
        QuotaSubjectType subjectType = validateSubject(bo);
        QuotaPeriod period = validatePeriod(bo.getPeriod());
        checkUnique(subjectType, bo.getSubjectId(), period, null);
        AiQuota entity = MapstructUtils.convert(bo, AiQuota.class);
        entity.setResetTime(period.nextResetTime(LocalDateTime.now()));
        entity.setUsedTokens(0L);
        entity.setUsedCost(BigDecimal.ZERO);
        boolean ok = quotaMapper.insert(entity) > 0;
        if (ok) {
            evictQuotaCache(entity.getQuotaId());
        }
        return ok;
    }

    @Override
    public Boolean update(AiQuotaBo bo) {
        if (bo.getQuotaId() == null) {
            throw new ServiceException("配额ID不能为空");
        }
        QuotaSubjectType subjectType = validateSubject(bo);
        QuotaPeriod period = validatePeriod(bo.getPeriod());
        AiQuota existing = quotaMapper.selectById(bo.getQuotaId());
        if (existing == null) {
            throw new ServiceException("配额不存在：" + bo.getQuotaId());
        }
        checkUnique(subjectType, bo.getSubjectId(), period, bo.getQuotaId());
        AiQuota entity = MapstructUtils.convert(bo, AiQuota.class);
        // 周期变更必须重算重置点：从「每月」改成「每日」后若沿用旧的月初时间，
        // 这个配额要到下个月才第一次清零，等于日限额一直不生效
        if (!period.is(existing.getPeriod())) {
            entity.setResetTime(period.nextResetTime(LocalDateTime.now()));
        }
        boolean ok = quotaMapper.updateById(entity) > 0;
        if (ok) {
            evictQuotaCache(entity.getQuotaId());
        }
        return ok;
    }

    /**
     * 校验并归一化配额主体：类型必须合法，全局配额的主体ID固定为0，部门/用户必须指定主体
     *
     * @return 归一化后的主体类型
     */
    private QuotaSubjectType validateSubject(AiQuotaBo bo) {
        QuotaSubjectType subjectType = QuotaSubjectType.ofNullable(bo.getSubjectType());
        if (subjectType == null) {
            throw new ServiceException("配额主体类型非法：" + bo.getSubjectType());
        }
        if (subjectType == QuotaSubjectType.GLOBAL) {
            bo.setSubjectId(0L);
        } else if (bo.getSubjectId() == null) {
            throw new ServiceException("按部门或用户配置配额时必须指定主体ID");
        }
        return subjectType;
    }

    private QuotaPeriod validatePeriod(String period) {
        QuotaPeriod value = QuotaPeriod.ofNullable(period);
        if (value == null) {
            throw new ServiceException("配额周期非法：" + period);
        }
        return value;
    }

    /**
     * 唯一性校验：一个主体在同一周期内只能有一条配额（对应表上的 uk_subject 唯一索引）
     * <p>
     * 提前校验是为了给出可读提示，避免重复提交时把数据库唯一键异常直接抛给前端。
     */
    private void checkUnique(QuotaSubjectType subjectType, Long subjectId, QuotaPeriod period, Long excludeQuotaId) {
        if (quotaMapper.countBySubject(subjectType.getCode(), subjectId, period.getCode(), excludeQuotaId) > 0) {
            throw new ServiceException("该主体在所选周期下已存在配额，请勿重复配置");
        }
    }

    @Override
    public Boolean deleteByIds(Long[] quotaIds) {
        boolean ok = quotaMapper.deleteByIds(Arrays.asList(quotaIds)) > 0;
        if (ok) {
            evictQuotaCache(quotaIds);
        }
        return ok;
    }

    @Override
    public Boolean reset(Long quotaId) {
        AiQuota quota = quotaMapper.selectById(quotaId);
        if (quota == null) {
            throw new ServiceException("配额不存在：" + quotaId);
        }
        QuotaPeriod period = QuotaPeriod.ofNullable(quota.getPeriod());
        boolean ok = quotaMapper.reset(quotaId,
            (period == null ? QuotaPeriod.MONTHLY : period).nextResetTime(LocalDateTime.now())) > 0;
        if (ok) {
            evictQuotaCache(quotaId);
        }
        return ok;
    }

    @Override
    public void assertAvailable(Long userId, Long deptId) {
        assertAvailable(userId, deptId, null);
    }

    @Override
    public void assertAvailable(Long userId, Long deptId, String traceId) {
        List<AiQuota> quotas = matchedQuotas(userId, deptId);
        if (StringUtils.isBlank(traceId)) {
            // 没有链路标识时无法关联预扣与释放，退化为只读校验
            checkAvailability(quotas);
            return;
        }
        long reserveTokens = Math.max(0, quotaProperties.getReserveTokens());
        long reserveCostMicros = RedisQuotaUsageStore.toMicros(quotaProperties.getReserveCost());
        for (AiQuota quota : quotas) {
            QuotaUsageStore.ReserveResult result = quotaUsageStore.reserve(
                traceId, quota, reserveTokens, reserveCostMicros, ttlSeconds(quota));
            if (result.permitted()) {
                log.debug("配额预扣成功 traceId={} quotaId={} reservedTokens={} reservedCostMicros={}",
                    traceId, quota.getQuotaId(), result.reservedTokens(), result.reservedCostMicros());
                continue;
            }
            // 本次调用已预扣成功的配额要回滚，避免占用额度
            quotaUsageStore.release(traceId);
            if (result.tokenQuotaExhausted()) {
                throw new AiCallRejectedException("Token 配额已用完（" + describe(quota) + "），请联系管理员调整额度");
            }
            throw new AiCallRejectedException("费用配额已用完（" + describe(quota) + "），请联系管理员调整额度");
        }
    }

    @Override
    public void release(String traceId) {
        if (StringUtils.isBlank(traceId)) {
            return;
        }
        try {
            quotaUsageStore.release(traceId);
        } catch (Exception e) {
            log.error("配额预扣释放失败 traceId={}", traceId, e);
        }
    }

    @Override
    public void accumulate(QuotaUsage usage) {
        long totalTokens = usage.totalTokens();
        if (totalTokens <= 0) {
            // 成功调用但厂商未返回用量时仍要结算预扣，否则预扣会一直挂到过期才释放
            settleZeroUsage(usage);
            return;
        }
        BigDecimal cost = modelPriceCache.cost(usage.modelId(), usage.promptTokens(), usage.completionTokens());
        long costMicros = RedisQuotaUsageStore.toMicros(cost);
        List<AiQuota> quotas = matchedQuotas(usage.userId(), usage.deptId());
        for (AiQuota quota : quotas) {
            try {
                quotaMapper.accumulate(quota.getQuotaId(), totalTokens, cost);
            } catch (Exception e) {
                log.error("配额用量累加失败，数据库用量与实时计数可能不一致 quotaId={}", quota.getQuotaId(), e);
                continue;
            }
            if (StringUtils.isNotBlank(usage.traceId())) {
                try {
                    // 成功调用：把调用前的预扣按「实际 - 预扣」结算，实时用量与数据库保持一致
                    quotaUsageStore.settle(usage.traceId(), quota, totalTokens, costMicros, ttlSeconds(quota));
                } catch (Exception e) {
                    log.warn("配额预扣结算失败，实时计数将在周期重置后恢复一致 traceId={} quotaId={}",
                        usage.traceId(), quota.getQuotaId(), e);
                }
            }
        }
    }

    // ------------------------------------------------------------------ 私有方法

    /**
     * 零用量成功调用的预扣结算：不累加数据库用量，只把调用前的预扣归零并清除
     */
    private void settleZeroUsage(QuotaUsage usage) {
        if (StringUtils.isBlank(usage.traceId())) {
            return;
        }
        for (AiQuota quota : matchedQuotas(usage.userId(), usage.deptId())) {
            try {
                quotaUsageStore.settle(usage.traceId(), quota, 0L, 0L, ttlSeconds(quota));
            } catch (Exception e) {
                log.warn("零用量调用的预扣结算失败，实时计数将在周期重置后恢复一致 traceId={} quotaId={}",
                    usage.traceId(), quota.getQuotaId(), e);
            }
        }
    }

    /**
     * 匹配命中的配额，顺序为「用户 → 部门 → 全局」，结果短 TTL 缓存
     * <p>
     * 全局层始终参与：用户与部门取不到时（后台任务、未绑定身份的调用）至少命中全局配额，
     * 保证所有 AI 调用都被同一份额度约束。缓存命中期间若到达任一配额的周期重置时间，
     * 立即失效并重新加载，由加载逻辑完成懒重置。
     */
    private List<AiQuota> matchedQuotas(Long userId, Long deptId) {
        LocalDateTime now = currentTime();
        String key = (userId == null ? "-" : userId) + ":" + (deptId == null ? "-" : deptId);
        CachedQuotas cached = quotaCache.get(key);
        if (cached != null && now.isBefore(cached.expireAt())
            && (cached.periodEnd() == null || now.isBefore(cached.periodEnd()))) {
            return cached.quotas();
        }
        List<AiQuota> quotas = loadQuotas(userId, deptId, now);
        LocalDateTime periodEnd = quotas.stream()
            .map(AiQuota::getResetTime)
            .filter(Objects::nonNull)
            .min(LocalDateTime::compareTo)
            .orElse(null);
        long cacheTtl = Math.max(1, quotaProperties.getCacheTtlSeconds());
        // 用户×部门组合基数有限，超过上限直接整体清空：不为淘汰维护额外结构，清空后下次访问重新加载
        if (quotaCache.size() >= CACHE_LIMIT) {
            quotaCache.clear();
        }
        quotaCache.put(key, new CachedQuotas(quotas, now.plusSeconds(cacheTtl), periodEnd));
        return quotas;
    }

    private List<AiQuota> loadQuotas(Long userId, Long deptId, LocalDateTime now) {
        List<AiQuota> result = new ArrayList<>(3);
        if (userId != null) {
            result.addAll(quotaMapper.selectEnabledBySubject(QuotaSubjectType.USER.getCode(), userId));
        }
        if (deptId != null) {
            result.addAll(quotaMapper.selectEnabledBySubject(QuotaSubjectType.DEPT.getCode(), deptId));
        }
        result.addAll(quotaMapper.selectEnabledBySubject(QuotaSubjectType.GLOBAL.getCode(), 0L));
        for (AiQuota quota : result) {
            refreshIfExpired(quota, now);
        }
        return result;
    }

    /**
     * 只读校验，不预扣（无链路标识或旧调用方使用）
     */
    private void checkAvailability(List<AiQuota> quotas) {
        for (AiQuota quota : quotas) {
            if (quota.getTokenLimit() != null && quota.getTokenLimit() > 0
                && quota.getUsedTokens() != null && quota.getUsedTokens() >= quota.getTokenLimit()) {
                throw new AiCallRejectedException("Token 配额已用完（" + describe(quota) + "），请联系管理员调整额度");
            }
            if (quota.getCostLimit() != null && quota.getCostLimit().signum() > 0
                && quota.getUsedCost() != null && quota.getUsedCost().compareTo(quota.getCostLimit()) >= 0) {
                throw new AiCallRejectedException("费用配额已用完（" + describe(quota) + "），请联系管理员调整额度");
            }
        }
    }

    /**
     * 清除配额匹配缓存，并清掉被变更配额的实时计数
     */
    private void evictQuotaCache(Long... quotaIds) {
        quotaCache.clear();
        if (quotaIds == null) {
            return;
        }
        for (Long quotaId : quotaIds) {
            if (quotaId != null) {
                quotaUsageStore.evict(quotaId);
            }
        }
    }

    /**
     * 实时计数有效期：到该配额的下次重置时间为止，最少 1 秒
     */
    private long ttlSeconds(AiQuota quota) {
        LocalDateTime now = currentTime();
        LocalDateTime resetTime = quota.getResetTime();
        if (resetTime == null || !resetTime.isAfter(now)) {
            QuotaPeriod period = QuotaPeriod.ofNullable(quota.getPeriod());
            resetTime = (period == null ? QuotaPeriod.MONTHLY : period).nextResetTime(now);
        }
        return Math.max(1, Duration.between(now, resetTime).getSeconds());
    }

    /**
     * 过期即清零，把重置点推到下个周期
     */
    private void refreshIfExpired(AiQuota quota, LocalDateTime now) {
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

    /**
     * 当前时间，独立成方法便于测试模拟时间推进（缓存过期与周期切换）
     */
    protected LocalDateTime currentTime() {
        return LocalDateTime.now();
    }

    /**
     * 缓存项：配额快照、缓存过期时间与其中最早的周期重置时间
     */
    private record CachedQuotas(List<AiQuota> quotas, LocalDateTime expireAt, LocalDateTime periodEnd) {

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
                vo.setSubjectName(GLOBAL_SUBJECT_NAME);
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
