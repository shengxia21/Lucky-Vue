package com.lucky.ai.service.impl;

import com.lucky.ai.domain.AiInvocationLog;
import com.lucky.ai.mapper.AiInvocationLogMapper;
import com.lucky.ai.quota.ModelPriceCache;
import com.lucky.common.ai.model.AiUsage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 调用日志落库
 * <p>
 * 成本是在这里算出来并落库的：评测的单次花费、审计页的费用统计都从这里取数。
 * 一旦漏写，页面上全是 0，而且不会报错——所以单独钉一个用例。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiInvocationLogServiceImplTest {

    @Mock
    private AiInvocationLogMapper logMapper;
    @Mock
    private ModelPriceCache modelPriceCache;

    @InjectMocks
    private AiInvocationLogServiceImpl logService;

    @Test
    @DisplayName("按模型单价计算成本并随日志落库")
    void writesCostWithLog() {
        when(modelPriceCache.cost(1L, 100, 50)).thenReturn(new BigDecimal("0.0006"));

        logService.accept(new AiUsage("trace-1", "chat", 9L, 3L, 2L, 1L,
            "gpt-4o-mini", "openai", 100, 50, 120L, true, null));

        ArgumentCaptor<AiInvocationLog> captor = ArgumentCaptor.forClass(AiInvocationLog.class);
        verify(logMapper).insert(captor.capture());
        AiInvocationLog entity = captor.getValue();
        assertThat(entity.getCost()).isEqualByComparingTo("0.0006");
        assertThat(entity.getTotalTokens()).isEqualTo(150);
        assertThat(entity.getTraceId()).isEqualTo("trace-1");
    }

}
