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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * 配额预扣的并发行为
 * <p>
 * 剩余额度只够 5 次预扣时，20 个并发请求应只有 5 个放行、其余快速拒绝；
 * 成功调用结算实际用量后，已用量回到真实值且不超过上限。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class QuotaReservationConcurrencyTest {

    private static final Long USER_ID = 9L;
    private static final Long DEPT_ID = 3L;
    private static final Long QUOTA_ID = 10L;
    private static final long TOKEN_LIMIT = 1000L;
    private static final long RESERVE_TOKENS = 200L;
    private static final long ACTUAL_TOKENS = 150L;

    @Mock
    private AiQuotaMapper quotaMapper;
    @Mock
    private ModelPriceCache modelPriceCache;
    @Mock
    private DeptService deptService;
    @Mock
    private UserService userService;

    @Test
    @DisplayName("20 个并发请求抢占 1000 Token 额度：仅 5 个预扣成功，结算后不超限")
    void concurrentRequestsCannotOvershootQuota() throws Exception {
        AiQuota quota = new AiQuota();
        quota.setQuotaId(QUOTA_ID);
        quota.setSubjectType(QuotaSubjectType.USER.getCode());
        quota.setSubjectId(USER_ID);
        quota.setPeriod(QuotaPeriod.MONTHLY.getCode());
        quota.setTokenLimit(TOKEN_LIMIT);
        quota.setUsedTokens(0L);
        quota.setCostLimit(BigDecimal.ZERO);
        quota.setUsedCost(BigDecimal.ZERO);
        quota.setResetTime(LocalDateTime.now().plusDays(1));
        when(quotaMapper.selectEnabledBySubject(eqType(QuotaSubjectType.USER), eq(USER_ID))).thenReturn(List.of(quota));
        when(quotaMapper.selectEnabledBySubject(eqType(QuotaSubjectType.DEPT), eq(DEPT_ID))).thenReturn(List.of());
        when(quotaMapper.selectEnabledBySubject(eqType(QuotaSubjectType.GLOBAL), eq(0L))).thenReturn(List.of());
        when(modelPriceCache.cost(1L, (int) ACTUAL_TOKENS, 0)).thenReturn(BigDecimal.ZERO);

        InMemoryQuotaUsageStore store = new InMemoryQuotaUsageStore();
        QuotaProperties properties = new QuotaProperties();
        properties.setReserveTokens(RESERVE_TOKENS);
        properties.setReserveCost(BigDecimal.ZERO);
        AiQuotaServiceImpl quotaService = new AiQuotaServiceImpl(quotaMapper, modelPriceCache, deptService,
            userService, store, properties);

        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger passed = new AtomicInteger();
        AtomicInteger rejected = new AtomicInteger();
        List<String> passedTraces = new java.util.concurrent.CopyOnWriteArrayList<>();
        try {
            List<Future<?>> futures = new java.util.ArrayList<>();
            for (int i = 0; i < threads; i++) {
                String traceId = "trace-" + i;
                futures.add(pool.submit(() -> {
                    try {
                        start.await();
                        quotaService.assertAvailable(USER_ID, DEPT_ID, traceId);
                        passed.incrementAndGet();
                        passedTraces.add(traceId);
                    } catch (ServiceException e) {
                        rejected.incrementAndGet();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(5, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(passed.get()).isEqualTo((int) (TOKEN_LIMIT / RESERVE_TOKENS));
        assertThat(rejected.get()).isEqualTo(threads - passed.get());
        assertThat(store.usedTokens.get(QUOTA_ID)).isEqualTo(TOKEN_LIMIT);

        // 模拟每个成功调用按实际用量结算
        for (String traceId : passedTraces) {
            quotaService.accumulate(new QuotaUsage(USER_ID, DEPT_ID, 1L, (int) ACTUAL_TOKENS, 0, traceId));
        }
        assertThat(store.usedTokens.get(QUOTA_ID)).isEqualTo(passed.get() * ACTUAL_TOKENS);
        assertThat(store.usedTokens.get(QUOTA_ID)).isLessThanOrEqualTo(TOKEN_LIMIT);
    }

    private static String eqType(QuotaSubjectType type) {
        return org.mockito.ArgumentMatchers.eq(type.getCode());
    }

    /**
     * 内存版实时用量存储，模拟 Redis 原子预扣语义（synchronized 串行化）
     */
    private static class InMemoryQuotaUsageStore implements QuotaUsageStore {

        private final Map<Long, Long> usedTokens = new ConcurrentHashMap<>();
        private final Map<String, Map<Long, Long>> reservations = new ConcurrentHashMap<>();

        @Override
        public synchronized ReserveResult reserve(String traceId, AiQuota quota, long reserveTokens,
                                                  long reserveCostMicros, long ttlSeconds) {
            long limit = quota.getTokenLimit() == null ? 0 : quota.getTokenLimit();
            long used = usedTokens.computeIfAbsent(quota.getQuotaId(),
                id -> quota.getUsedTokens() == null ? 0L : quota.getUsedTokens());
            if (limit > 0 && used >= limit) {
                return ReserveResult.tokenExhausted();
            }
            long reserve = limit > 0 ? Math.min(reserveTokens, limit - used) : 0;
            if (reserve > 0) {
                usedTokens.put(quota.getQuotaId(), used + reserve);
                reservations.computeIfAbsent(traceId, key -> new ConcurrentHashMap<>())
                    .merge(quota.getQuotaId(), reserve, Long::sum);
            }
            return ReserveResult.allowed();
        }

        @Override
        public synchronized void settle(String traceId, AiQuota quota, long actualTokens,
                                        long actualCostMicros, long ttlSeconds) {
            Map<Long, Long> byQuota = reservations.get(traceId);
            long reserved = byQuota == null ? 0 : byQuota.getOrDefault(quota.getQuotaId(), 0L);
            usedTokens.merge(quota.getQuotaId(), actualTokens - reserved, Long::sum);
            if (byQuota != null) {
                byQuota.remove(quota.getQuotaId());
                if (byQuota.isEmpty()) {
                    reservations.remove(traceId);
                }
            }
        }

        @Override
        public synchronized void release(String traceId) {
            Map<Long, Long> byQuota = reservations.remove(traceId);
            if (byQuota == null) {
                return;
            }
            byQuota.forEach((quotaId, reserved) -> usedTokens.merge(quotaId, -reserved, Long::sum));
        }

        @Override
        public synchronized void evict(Long quotaId) {
            usedTokens.remove(quotaId);
        }

    }

}
