package com.lucky.ai.service.impl;

import com.lucky.ai.domain.AiQuota;
import com.lucky.ai.enums.QuotaPeriod;
import com.lucky.ai.enums.QuotaSubjectType;
import com.lucky.ai.mapper.AiQuotaMapper;
import com.lucky.ai.model.ModelPriceCache;
import com.lucky.ai.config.QuotaProperties;
import com.lucky.ai.domain.model.QuotaUsage;
import com.lucky.ai.quota.QuotaUsageStore;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.system.api.DeptService;
import com.lucky.system.api.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 配额预扣、短 TTL 缓存与结算
 * <p>
 * 锁四件事：调用前按估算值预扣；任一配额不足立即拒绝并回滚已预扣的部分；
 * 同一主体的配额匹配结果在 TTL 内复用查询，配额变更与周期切换时失效；
 * 调用成功后按「实际 - 预扣」结算。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiQuotaReservationTest {

    private static final Long USER_ID = 9L;
    private static final Long DEPT_ID = 3L;
    private static final Long USER_QUOTA_ID = 10L;
    private static final Long DEPT_QUOTA_ID = 20L;
    private static final Long GLOBAL_QUOTA_ID = 30L;

    @Mock
    private AiQuotaMapper quotaMapper;
    @Mock
    private ModelPriceCache modelPriceCache;
    @Mock
    private DeptService deptService;
    @Mock
    private UserService userService;
    @Mock
    private QuotaUsageStore quotaUsageStore;

    private MutableTimeQuotaService quotaService;

    @BeforeEach
    void setUp() {
        QuotaProperties properties = new QuotaProperties();
        properties.setReserveTokens(256L);
        properties.setReserveCost(new BigDecimal("0.01"));
        properties.setCacheTtlSeconds(5L);
        quotaService = new MutableTimeQuotaService(quotaMapper, modelPriceCache, deptService, userService,
            quotaUsageStore, properties);
    }

    @Test
    @DisplayName("调用前校验：按估算值对用户、部门、全局三层逐一预扣")
    void reservesEstimatedQuotaForAllMatchedLevels() {
        AiQuota user = quota(USER_QUOTA_ID, QuotaSubjectType.USER.getCode(), USER_ID);
        AiQuota dept = quota(DEPT_QUOTA_ID, QuotaSubjectType.DEPT.getCode(), DEPT_ID);
        AiQuota global = quota(GLOBAL_QUOTA_ID, QuotaSubjectType.GLOBAL.getCode(), 0L);
        mockQuotas(user, dept, global);
        when(quotaUsageStore.reserve(anyString(), any(), anyLong(), anyLong(), anyLong()))
            .thenReturn(QuotaUsageStore.ReserveResult.allowed());

        quotaService.assertAvailable(USER_ID, DEPT_ID, "trace-1");

        verify(quotaUsageStore).reserve(eq("trace-1"), eq(user), eq(256L), eq(10_000L), anyLong());
        verify(quotaUsageStore).reserve(eq("trace-1"), eq(dept), eq(256L), eq(10_000L), anyLong());
        verify(quotaUsageStore).reserve(eq("trace-1"), eq(global), eq(256L), eq(10_000L), anyLong());
    }

    @Test
    @DisplayName("任一层配额不足：立即拒绝并回滚本次已预扣的部分，不再校验后续层级")
    void rejectsFastAndReleasesPartialReservation() {
        AiQuota user = quota(USER_QUOTA_ID, QuotaSubjectType.USER.getCode(), USER_ID);
        AiQuota dept = quota(DEPT_QUOTA_ID, QuotaSubjectType.DEPT.getCode(), DEPT_ID);
        AiQuota global = quota(GLOBAL_QUOTA_ID, QuotaSubjectType.GLOBAL.getCode(), 0L);
        mockQuotas(user, dept, global);
        when(quotaUsageStore.reserve(eq("trace-1"), eq(user), anyLong(), anyLong(), anyLong()))
            .thenReturn(QuotaUsageStore.ReserveResult.allowed());
        when(quotaUsageStore.reserve(eq("trace-1"), eq(dept), anyLong(), anyLong(), anyLong()))
            .thenReturn(QuotaUsageStore.ReserveResult.tokenExhausted());

        assertThatThrownBy(() -> quotaService.assertAvailable(USER_ID, DEPT_ID, "trace-1"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("Token 配额已用完")
            .hasMessageContaining("部门");

        verify(quotaUsageStore).release("trace-1");
        verify(quotaUsageStore, never()).reserve(eq("trace-1"), eq(global), anyLong(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("费用配额不足：同样立即拒绝并给出费用配额提示")
    void rejectsWithCostExhaustedMessage() {
        AiQuota user = quota(USER_QUOTA_ID, QuotaSubjectType.USER.getCode(), USER_ID);
        mockQuotas(user, null, null);
        when(quotaUsageStore.reserve(eq("trace-1"), eq(user), anyLong(), anyLong(), anyLong()))
            .thenReturn(QuotaUsageStore.ReserveResult.costExhausted());

        assertThatThrownBy(() -> quotaService.assertAvailable(USER_ID, DEPT_ID, "trace-1"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("费用配额已用完");

        verify(quotaUsageStore).release("trace-1");
    }

    @Test
    @DisplayName("缓存命中：TTL 内同一用户的配额匹配只查一次数据库")
    void reusesMatchedQuotasWithinCacheTtl() {
        mockQuotas(quota(USER_QUOTA_ID, QuotaSubjectType.USER.getCode(), USER_ID), null, null);
        when(quotaUsageStore.reserve(anyString(), any(), anyLong(), anyLong(), anyLong()))
            .thenReturn(QuotaUsageStore.ReserveResult.allowed());

        quotaService.assertAvailable(USER_ID, DEPT_ID, "trace-1");
        quotaService.assertAvailable(USER_ID, DEPT_ID, "trace-2");

        verify(quotaMapper, times(1)).selectEnabledBySubject(QuotaSubjectType.USER.getCode(), USER_ID);
        verify(quotaMapper, times(1)).selectEnabledBySubject(QuotaSubjectType.DEPT.getCode(), DEPT_ID);
        verify(quotaMapper, times(1)).selectEnabledBySubject(QuotaSubjectType.GLOBAL.getCode(), 0L);
        verify(quotaUsageStore, times(2)).reserve(anyString(), any(), anyLong(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("配额变更：重置后缓存失效并清除实时计数，下一次校验重新加载")
    void evictsCacheWhenQuotaChanged() {
        AiQuota user = quota(USER_QUOTA_ID, QuotaSubjectType.USER.getCode(), USER_ID);
        mockQuotas(user, null, null);
        when(quotaUsageStore.reserve(anyString(), any(), anyLong(), anyLong(), anyLong()))
            .thenReturn(QuotaUsageStore.ReserveResult.allowed());
        quotaService.assertAvailable(USER_ID, DEPT_ID, "trace-1");
        when(quotaMapper.selectById(USER_QUOTA_ID)).thenReturn(user);
        when(quotaMapper.reset(eq(USER_QUOTA_ID), any(LocalDateTime.class))).thenReturn(1);

        quotaService.reset(USER_QUOTA_ID);
        quotaService.assertAvailable(USER_ID, DEPT_ID, "trace-2");

        verify(quotaUsageStore).evict(USER_QUOTA_ID);
        verify(quotaMapper, times(2)).selectEnabledBySubject(QuotaSubjectType.USER.getCode(), USER_ID);
    }

    @Test
    @DisplayName("周期切换：缓存到达任一配额的重置时间即失效，并触发懒重置")
    void evictsCacheOnPeriodSwitch() {
        AiQuota user = quota(USER_QUOTA_ID, QuotaSubjectType.USER.getCode(), USER_ID);
        LocalDateTime firstLoad = quotaService.now.get();
        user.setResetTime(firstLoad.plusHours(1));
        mockQuotas(user, null, null);
        when(quotaUsageStore.reserve(anyString(), any(), anyLong(), anyLong(), anyLong()))
            .thenReturn(QuotaUsageStore.ReserveResult.allowed());
        quotaService.assertAvailable(USER_ID, DEPT_ID, "trace-1");
        clearInvocations(quotaMapper);
        when(quotaMapper.reset(eq(USER_QUOTA_ID), any(LocalDateTime.class))).thenReturn(1);

        // 时间推进到周期重置之后
        quotaService.now.set(firstLoad.plusHours(2));
        assertThatCode(() -> quotaService.assertAvailable(USER_ID, DEPT_ID, "trace-2"))
            .doesNotThrowAnyException();

        verify(quotaMapper, times(1)).reset(eq(USER_QUOTA_ID), any(LocalDateTime.class));
        verify(quotaMapper, times(1)).selectEnabledBySubject(QuotaSubjectType.USER.getCode(), USER_ID);
    }

    @Test
    @DisplayName("调用成功：按实际用量结算预扣差额，数据库与实时计数同步更新")
    void settlesReservationWithActualUsage() {
        AiQuota user = quota(USER_QUOTA_ID, QuotaSubjectType.USER.getCode(), USER_ID);
        mockQuotas(user, null, null);
        when(modelPriceCache.cost(1L, 1000, 500)).thenReturn(new BigDecimal("0.006"));

        quotaService.accumulate(new QuotaUsage(USER_ID, DEPT_ID, 1L, 1000, 500, "trace-1"));

        verify(quotaMapper).accumulate(USER_QUOTA_ID, 1500L, new BigDecimal("0.006"));
        verify(quotaUsageStore).settle(eq("trace-1"), eq(user), eq(1500L), eq(6_000L), anyLong());
    }

    @Test
    @DisplayName("释放预扣：空链路标识直接忽略，避免误删其他调用记录")
    void releaseDelegatesToStoreOnlyForTraceId() {
        quotaService.release("trace-1");
        quotaService.release(" ");
        quotaService.release(null);

        verify(quotaUsageStore, times(1)).release("trace-1");
    }

    private void mockQuotas(AiQuota user, AiQuota dept, AiQuota global) {
        when(quotaMapper.selectEnabledBySubject(QuotaSubjectType.USER.getCode(), USER_ID))
            .thenReturn(user == null ? List.of() : List.of(user));
        when(quotaMapper.selectEnabledBySubject(QuotaSubjectType.DEPT.getCode(), DEPT_ID))
            .thenReturn(dept == null ? List.of() : List.of(dept));
        when(quotaMapper.selectEnabledBySubject(QuotaSubjectType.GLOBAL.getCode(), 0L))
            .thenReturn(global == null ? List.of() : List.of(global));
    }

    private AiQuota quota(Long quotaId, String subjectType, Long subjectId) {
        AiQuota quota = new AiQuota();
        quota.setQuotaId(quotaId);
        quota.setSubjectType(subjectType);
        quota.setSubjectId(subjectId);
        quota.setPeriod(QuotaPeriod.MONTHLY.getCode());
        quota.setTokenLimit(10_000L);
        quota.setUsedTokens(0L);
        quota.setCostLimit(BigDecimal.ZERO);
        quota.setUsedCost(BigDecimal.ZERO);
        quota.setResetTime(quotaService.now.get().plusDays(1));
        return quota;
    }

    /**
     * 可手动推进当前时间的配额服务，用于测试缓存过期与周期切换
     */
    private static class MutableTimeQuotaService extends AiQuotaServiceImpl {

        private final AtomicReference<LocalDateTime> now = new AtomicReference<>(LocalDateTime.now());

        private MutableTimeQuotaService(AiQuotaMapper quotaMapper, ModelPriceCache modelPriceCache,
                                        DeptService deptService, UserService userService,
                                        QuotaUsageStore quotaUsageStore, QuotaProperties quotaProperties) {
            super(quotaMapper, modelPriceCache, deptService, userService, quotaUsageStore, quotaProperties);
        }

        @Override
        protected LocalDateTime currentTime() {
            return now.get();
        }

    }

}
