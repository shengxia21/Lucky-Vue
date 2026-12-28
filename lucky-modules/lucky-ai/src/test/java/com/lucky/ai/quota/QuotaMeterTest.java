package com.lucky.ai.quota;

import com.lucky.ai.domain.model.QuotaUsage;
import com.lucky.ai.service.IAiQuotaService;
import com.lucky.common.ai.model.AiUsage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 配额计量与评测流量隔离
 * <p>
 * 评测调用只用于评估质量，不应把消耗算进生产配额，否则运营配额会被评测批次挤占。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class QuotaMeterTest {

    @Mock
    private IAiQuotaService quotaService;

    @InjectMocks
    private QuotaMeter quotaMeter;

    @Test
    @DisplayName("生产流量的成功调用累加配额并携带链路标识")
    void accumulatesProductionUsage() {
        quotaMeter.accept(usage("rag", true));

        ArgumentCaptor<QuotaUsage> captor = ArgumentCaptor.forClass(QuotaUsage.class);
        verify(quotaService).accumulate(captor.capture());
        assertThat(captor.getValue().traceId()).isEqualTo("trace-1");
        assertThat(captor.getValue().totalTokens()).isEqualTo(150);
    }

    @Test
    @DisplayName("评测流量（eval: 前缀）不计入生产配额")
    void ignoresEvalUsage() {
        quotaMeter.accept(usage("eval:rag", true));

        verify(quotaService, never()).accumulate(any());
    }

    @Test
    @DisplayName("失败调用不计费，也不进入配额累加")
    void ignoresFailedUsage() {
        quotaMeter.accept(usage("chat", false));

        verify(quotaService, never()).accumulate(any());
    }

    private AiUsage usage(String scene, boolean success) {
        return new AiUsage("trace-1", scene, 9L, 3L, 2L, 1L, "gpt-4o-mini", "openai",
            100, 50, 120L, success, success ? null : "failed");
    }

}
