package com.lucky.ai.service.impl;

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
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.system.api.DeptService;
import com.lucky.system.api.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 配额校验与累加
 * <p>
 * 配额是「花不花钱」的闸门，出错方式还特别隐蔽：拦早了业务用不了，拦晚了额度被穿透。
 * 这里锁三层校验、超限拦截、懒重置与三层累加。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiQuotaServiceImplTest {

    private static final Long USER_ID = 9L;
    private static final Long DEPT_ID = 3L;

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

    private AiQuotaServiceImpl quotaService;

    @BeforeEach
    void setUp() {
        quotaService = new AiQuotaServiceImpl(quotaMapper, modelPriceCache, deptService, userService,
            quotaUsageStore, new QuotaProperties());
    }

    @Test
    @DisplayName("用户配额用尽：调用前拦截，提示可读")
    void blocksWhenUserQuotaExhausted() {
        mockQuotas(userQuota(10L, 1000L, futureReset()), null, null);

        assertThatThrownBy(() -> quotaService.assertAvailable(USER_ID, DEPT_ID))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("Token 配额已用完");
    }

    @Test
    @DisplayName("费用配额用尽：同样拦截，避免只限额 Token 时费用失控")
    void blocksWhenCostQuotaExhausted() {
        AiQuota quota = userQuota(100L, 10L, futureReset());
        quota.setCostLimit(new BigDecimal("1.0000"));
        quota.setUsedCost(new BigDecimal("1.2000"));
        mockQuotas(quota, null, null);

        assertThatThrownBy(() -> quotaService.assertAvailable(USER_ID, DEPT_ID))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("费用配额已用完");
    }

    @Test
    @DisplayName("额度未用尽：放行，且不写库")
    void allowsWhenQuotaAvailable() {
        mockQuotas(userQuota(100L, 20L, futureReset()), null, null);

        assertThatCode(() -> quotaService.assertAvailable(USER_ID, DEPT_ID)).doesNotThrowAnyException();
        verify(quotaMapper, never()).reset(anyLong(), any());
    }

    @Test
    @DisplayName("已过重置时间：先清零再判断，用满的历史不阻塞当前周期")
    void refreshesExpiredQuotaBeforeChecking() {
        AiQuota expired = userQuota(10L, 1000L, LocalDateTime.now().minusDays(1));
        mockQuotas(expired, null, null);
        when(quotaMapper.reset(eq(10L), any(LocalDateTime.class))).thenReturn(1);

        assertThatCode(() -> quotaService.assertAvailable(USER_ID, DEPT_ID)).doesNotThrowAnyException();
        verify(quotaMapper).reset(eq(10L), any(LocalDateTime.class));
    }

    @Test
    @DisplayName("用量为 0 的调用不累加，避免无谓写库")
    void skipsAccumulateWhenNoTokens() {
        quotaService.accumulate(new QuotaUsage(USER_ID, DEPT_ID, 1L, 0, 0));

        verify(quotaMapper, never()).selectEnabledBySubject(any(), anyLong());
        verify(quotaMapper, never()).accumulate(anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("成功调用但用量为 0：只结算清除预扣，不写数据库用量")
    void settlesReservationWhenSuccessfulButZeroTokens() {
        mockQuotas(userQuota(100L, 0L, futureReset()), null, null);

        quotaService.accumulate(new QuotaUsage(USER_ID, DEPT_ID, 1L, 0, 0, "trace-zero"));

        verify(quotaMapper, never()).accumulate(anyLong(), anyLong(), any());
        verify(quotaUsageStore).settle(eq("trace-zero"), any(AiQuota.class), eq(0L), eq(0L), anyLong());
    }

    @Test
    @DisplayName("累加：用户、部门、全局三层同时记账，金额按单价计算")
    void accumulatesAcrossThreeLevels() {
        mockQuotas(userQuota(100L, 10L, futureReset()), deptQuota(200L, 10L, futureReset()),
            globalQuota(300L, 10L, futureReset()));
        when(modelPriceCache.cost(1L, 1000, 500)).thenReturn(new BigDecimal("0.006"));

        quotaService.accumulate(new QuotaUsage(USER_ID, DEPT_ID, 1L, 1000, 500));

        verify(quotaMapper, times(3)).accumulate(anyLong(), eq(1500L), eq(new BigDecimal("0.006")));
    }

    @Test
    @DisplayName("手动重置：按配额自身周期把重置点推到下个周期")
    void resetsToNextPeriod() {
        AiQuota quota = userQuota(100L, 100L, futureReset());
        quota.setPeriod(QuotaPeriod.DAILY.getCode());
        when(quotaMapper.selectById(10L)).thenReturn(quota);
        when(quotaMapper.reset(eq(10L), any(LocalDateTime.class))).thenReturn(1);

        assertThat(quotaService.reset(10L)).isTrue();

        ArgumentCaptor<LocalDateTime> captor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(quotaMapper).reset(eq(10L), captor.capture());
        // 日配额的重置点应落在「明天零点」附近，不依赖具体时间点，避免跨天跑测试时抖动
        assertThat(captor.getValue()).isAfter(LocalDateTime.now().minusMinutes(1));
        assertThat(captor.getValue()).isBefore(LocalDateTime.now().plusDays(2));
    }

    @Test
    @DisplayName("列表：主体名称由后端按ID回填，不依赖页面的部门树与用户列表权限")
    void fillsSubjectNameForList() {
        // 全局配额单独查询且排在最前，部门/用户配额走数据范围过滤后的分页结果
        when(quotaMapper.selectGlobalQuotaList(any()))
            .thenReturn(List.of(quotaVo(QuotaSubjectType.GLOBAL.getCode(), 0L)));
        when(quotaMapper.countScopedQuotaList(any())).thenReturn(2L);
        when(quotaMapper.selectScopedQuotaList(any(), eq(0L), eq(9L))).thenReturn(List.of(
            quotaVo(QuotaSubjectType.DEPT.getCode(), DEPT_ID),
            quotaVo(QuotaSubjectType.USER.getCode(), USER_ID)));
        when(deptService.selectDeptNamesByIds(Set.of(DEPT_ID))).thenReturn(Map.of(DEPT_ID, "研发部门"));
        when(userService.selectUserNicksByIds(Set.of(USER_ID))).thenReturn(Map.of(USER_ID, "测试用户"));

        List<AiQuotaVo> rows = quotaService.queryPage(new AiQuotaBo(), new PageQuery(10, 1)).getRows().stream().toList();

        assertThat(rows).extracting(AiQuotaVo::getSubjectName).containsExactly("全局", "研发部门", "测试用户");
    }

    @Test
    @DisplayName("列表：主体已删除时名称留空，由页面回退显示ID，不报错")
    void leavesSubjectNameEmptyWhenSubjectMissing() {
        when(quotaMapper.selectGlobalQuotaList(any())).thenReturn(List.of());
        when(quotaMapper.countScopedQuotaList(any())).thenReturn(1L);
        when(quotaMapper.selectScopedQuotaList(any(), eq(0L), eq(10L)))
            .thenReturn(List.of(quotaVo(QuotaSubjectType.USER.getCode(), 404L)));
        when(userService.selectUserNicksByIds(Set.of(404L))).thenReturn(Map.of());

        List<AiQuotaVo> rows = quotaService.queryPage(new AiQuotaBo(), new PageQuery(10, 1)).getRows().stream().toList();

        assertThat(rows).extracting(AiQuotaVo::getSubjectName).containsOnlyNulls();
    }

    @Test
    @DisplayName("新增配额：主体类型非法时直接拒绝，不进入唯一性校验")
    void insertRejectsIllegalSubjectType() {
        AiQuotaBo bo = quotaBo("team", 9L, QuotaPeriod.MONTHLY.getCode());

        assertThatThrownBy(() -> quotaService.insert(bo))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("配额主体类型非法");
        verify(quotaMapper, never()).countBySubject(any(), any(), any(), any());
        verify(quotaMapper, never()).insert(any(AiQuota.class));
    }

    @Test
    @DisplayName("新增配额：部门或用户主体未指定主体ID时拒绝")
    void insertRejectsMissingSubjectId() {
        AiQuotaBo bo = quotaBo(QuotaSubjectType.DEPT.getCode(), null, QuotaPeriod.DAILY.getCode());

        assertThatThrownBy(() -> quotaService.insert(bo))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("必须指定主体ID");
        verify(quotaMapper, never()).insert(any(AiQuota.class));
    }

    @Test
    @DisplayName("新增全局配额：主体ID强制归零后再做唯一性校验，重复配置给出可读提示")
    void insertNormalizesGlobalSubjectIdAndRejectsDuplicate() {
        AiQuotaBo bo = quotaBo(QuotaSubjectType.GLOBAL.getCode(), 99L, QuotaPeriod.MONTHLY.getCode());
        when(quotaMapper.countBySubject(QuotaSubjectType.GLOBAL.getCode(), 0L,
            QuotaPeriod.MONTHLY.getCode(), null)).thenReturn(1L);

        assertThatThrownBy(() -> quotaService.insert(bo))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("已存在配额");
        assertThat(bo.getSubjectId()).isZero();
        verify(quotaMapper, never()).insert(any(AiQuota.class));
    }

    @Test
    @DisplayName("修改配额：周期非法时拒绝且不写库")
    void updateRejectsIllegalPeriod() {
        AiQuotaBo bo = quotaBo(QuotaSubjectType.USER.getCode(), USER_ID, "weekly");
        bo.setQuotaId(10L);

        assertThatThrownBy(() -> quotaService.update(bo))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("配额周期非法");
        verify(quotaMapper, never()).updateById(any(AiQuota.class));
    }

    @Test
    @DisplayName("修改配额：同主体同周期已存在其它配额时拒绝，并排除自身")
    void updateRejectsDuplicateSubjectPeriod() {
        AiQuotaBo bo = quotaBo(QuotaSubjectType.USER.getCode(), USER_ID, QuotaPeriod.MONTHLY.getCode());
        bo.setQuotaId(10L);
        when(quotaMapper.selectById(10L)).thenReturn(userQuota(10L, 0L, futureReset()));
        when(quotaMapper.countBySubject(QuotaSubjectType.USER.getCode(), USER_ID,
            QuotaPeriod.MONTHLY.getCode(), 10L)).thenReturn(1L);

        assertThatThrownBy(() -> quotaService.update(bo))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("已存在配额");
        verify(quotaMapper, never()).updateById(any(AiQuota.class));
    }

    // ------------------------------------------------------------------ 构造

    private AiQuotaBo quotaBo(String subjectType, Long subjectId, String period) {
        AiQuotaBo bo = new AiQuotaBo();
        bo.setSubjectType(subjectType);
        bo.setSubjectId(subjectId);
        bo.setPeriod(period);
        bo.setTokenLimit(1000L);
        return bo;
    }

    /**
     * 按三层顺序桩好查询结果，未提供的层返回空集合
     */
    private void mockQuotas(AiQuota user, AiQuota dept, AiQuota global) {
        // 部分用例在用户层就抛出，后面两层的桩不会被执行，这里统一宽松处理
        lenient().when(quotaMapper.selectEnabledBySubject(QuotaSubjectType.USER.getCode(), USER_ID))
            .thenReturn(user == null ? List.of() : List.of(user));
        lenient().when(quotaMapper.selectEnabledBySubject(QuotaSubjectType.DEPT.getCode(), DEPT_ID))
            .thenReturn(dept == null ? List.of() : List.of(dept));
        lenient().when(quotaMapper.selectEnabledBySubject(QuotaSubjectType.GLOBAL.getCode(), 0L))
            .thenReturn(global == null ? List.of() : List.of(global));
    }

    private LocalDateTime futureReset() {
        return LocalDateTime.now().plusDays(1);
    }

    private AiQuotaVo quotaVo(String subjectType, Long subjectId) {
        AiQuotaVo vo = new AiQuotaVo();
        vo.setSubjectType(subjectType);
        vo.setSubjectId(subjectId);
        return vo;
    }

    private AiQuota userQuota(Long quotaId, Long used, LocalDateTime resetTime) {
        return quota(quotaId, QuotaSubjectType.USER.getCode(), USER_ID, used, resetTime);
    }

    private AiQuota deptQuota(Long quotaId, Long used, LocalDateTime resetTime) {
        return quota(quotaId, QuotaSubjectType.DEPT.getCode(), DEPT_ID, used, resetTime);
    }

    private AiQuota globalQuota(Long quotaId, Long used, LocalDateTime resetTime) {
        return quota(quotaId, QuotaSubjectType.GLOBAL.getCode(), 0L, used, resetTime);
    }

    private AiQuota quota(Long quotaId, String subjectType, Long subjectId, Long used, LocalDateTime resetTime) {
        AiQuota quota = new AiQuota();
        quota.setQuotaId(quotaId);
        quota.setSubjectType(subjectType);
        quota.setSubjectId(subjectId);
        quota.setPeriod(QuotaPeriod.MONTHLY.getCode());
        quota.setTokenLimit(1000L);
        quota.setUsedTokens(used);
        quota.setCostLimit(BigDecimal.ZERO);
        quota.setUsedCost(BigDecimal.ZERO);
        quota.setResetTime(resetTime);
        return quota;
    }

}
