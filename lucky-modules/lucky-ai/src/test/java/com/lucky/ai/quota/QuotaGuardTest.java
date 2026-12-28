package com.lucky.ai.quota;

import com.lucky.ai.service.IAiQuotaService;
import com.lucky.common.ai.model.AiCallContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 配额守卫与网关的成对回调
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class QuotaGuardTest {

    @Mock
    private IAiQuotaService quotaService;

    @Test
    @DisplayName("调用前校验携带链路标识触发预扣，调用结束回执释放未结算的预扣")
    void beforeAndAfterCallCarryTraceId() {
        QuotaGuard guard = new QuotaGuard(quotaService);
        AiCallContext context = AiCallContext.of("trace-1", "chat", 9L, 3L);

        guard.beforeCall(context);
        guard.afterCall(context, false);

        verify(quotaService).assertAvailable(9L, 3L, "trace-1");
        verify(quotaService).release("trace-1");
    }

    @Test
    @DisplayName("成功回执不按链路释放预扣，避免误删同一链路后续调用的预扣")
    void successDoesNotReleaseReservation() {
        QuotaGuard guard = new QuotaGuard(quotaService);
        AiCallContext context = AiCallContext.of("trace-1", "chat", 9L, 3L);

        guard.beforeCall(context);
        guard.afterCall(context, true);

        verify(quotaService).assertAvailable(9L, 3L, "trace-1");
        verify(quotaService, never()).release(any());
    }

    @Test
    @DisplayName("上下文缺失：至少校验全局配额，且不触发按链路的释放")
    void handlesMissingContext() {
        QuotaGuard guard = new QuotaGuard(quotaService);

        guard.beforeCall(null);
        guard.afterCall(null, false);

        verify(quotaService).assertAvailable(null, null);
        verify(quotaService, never()).release(null);
    }

    @Test
    @DisplayName("评测流量：不校验也不占用生产配额，失败回执不触发释放")
    void skipsQuotaForEvalTraffic() {
        QuotaGuard guard = new QuotaGuard(quotaService);
        AiCallContext context = AiCallContext.of("trace-eval", "eval:rag", 9L, 3L);

        guard.beforeCall(context);
        guard.afterCall(context, false);

        verify(quotaService, never()).assertAvailable(any(), any(), any());
        verify(quotaService, never()).release(any());
    }

}
