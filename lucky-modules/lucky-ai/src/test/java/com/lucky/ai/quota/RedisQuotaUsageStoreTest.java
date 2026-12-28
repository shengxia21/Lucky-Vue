package com.lucky.ai.quota;

import com.lucky.ai.domain.AiQuota;
import com.lucky.common.core.exception.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Redis 配额实时存储
 * <p>
 * 锁脚本返回值解析与入参口径：Token 费用统一换算成微元整数传参，避免浮点误差；
 * 脚本返回 1 / 2 分别映射 Token / 费用超限。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class RedisQuotaUsageStoreTest {

    @Mock
    private StringRedisTemplate redisTemplate;

    @Test
    @DisplayName("预扣：解析脚本返回码，按微元整数传入配额上限与基准用量")
    @SuppressWarnings("unchecked")
    void reservePassesQuotaSnapshotAndParsesResult() {
        AiQuota quota = new AiQuota();
        quota.setQuotaId(10L);
        quota.setTokenLimit(1000L);
        quota.setCostLimit(new BigDecimal("1.5"));
        quota.setUsedTokens(100L);
        quota.setUsedCost(new BigDecimal("0.25"));
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(Object[].class)))
            .thenReturn("0;256;10000");
        RedisQuotaUsageStore store = new RedisQuotaUsageStore(redisTemplate);

        QuotaUsageStore.ReserveResult result = store.reserve("trace-1", quota, 256L, 10_000L, 3600L);

        assertThat(result.permitted()).isTrue();
        assertThat(result.reservedTokens()).isEqualTo(256L);
        assertThat(result.reservedCostMicros()).isEqualTo(10_000L);
        ArgumentCaptor<List<String>> keysCaptor = ArgumentCaptor.forClass(List.class);
        ArgumentCaptor<Object[]> argsCaptor = ArgumentCaptor.forClass(Object[].class);
        verify(redisTemplate).execute(ArgumentMatchers.any(RedisScript.class), keysCaptor.capture(),
            argsCaptor.capture());
        assertThat(keysCaptor.getValue()).containsExactly("ai:quota:rt:10", "ai:quota:resv:trace-1");
        assertThat(argsCaptor.getValue()).containsExactly(
            "10", "1000", "1500000", "256", "10000", "100", "250000", "3600", "1800");
    }

    @Test
    @DisplayName("预扣：脚本返回 1 表示 Token 超限，返回 2 表示费用超限")
    @SuppressWarnings("unchecked")
    void reserveMapsExhaustedCodes() {
        AiQuota quota = new AiQuota();
        quota.setQuotaId(10L);
        RedisQuotaUsageStore store = new RedisQuotaUsageStore(redisTemplate);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(Object[].class)))
            .thenReturn("1;0;0")
            .thenReturn("2;0;0");

        assertThat(store.reserve("trace-1", quota, 256L, 0L, 60L).tokenQuotaExhausted()).isTrue();
        assertThat(store.reserve("trace-2", quota, 256L, 0L, 60L).permitted()).isFalse();
    }

    @Test
    @DisplayName("预扣：脚本返回为空、未知状态码或乱码时按拒绝处理，不静默放行")
    @SuppressWarnings("unchecked")
    void reserveRejectsUnparseableResult() {
        AiQuota quota = new AiQuota();
        quota.setQuotaId(10L);
        RedisQuotaUsageStore store = new RedisQuotaUsageStore(redisTemplate);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(Object[].class)))
            .thenReturn(null)
            .thenReturn("oops")
            .thenReturn("9;0;0")
            .thenReturn("0;abc;0");

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> store.reserve("trace-x", quota, 256L, 0L, 60L))
                .isInstanceOf(ServiceException.class)
                .hasMessageContaining("配额校验失败");
        }
        verify(redisTemplate, times(4)).execute(any(RedisScript.class), anyList(), any(Object[].class));
    }

    @Test
    @DisplayName("金额换算微元：保留 6 位小数并做四舍五入")
    void convertsCostToMicros() {
        assertThat(RedisQuotaUsageStore.toMicros(new BigDecimal("0.006"))).isEqualTo(6000L);
        assertThat(RedisQuotaUsageStore.toMicros(new BigDecimal("1.2345675"))).isEqualTo(1_234_568L);
        assertThat(RedisQuotaUsageStore.toMicros(BigDecimal.ZERO)).isZero();
        assertThat(RedisQuotaUsageStore.toMicros(null)).isZero();
    }

}
