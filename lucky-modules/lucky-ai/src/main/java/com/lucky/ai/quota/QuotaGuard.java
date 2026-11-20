package com.lucky.ai.quota;

import com.lucky.ai.service.IAiQuotaService;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.spi.AiCallGuard;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 配额校验拦截
 * <p>
 * 挂在网关的调用前检查点，超限直接中断，避免「先消耗再拒绝」。
 *
 * @author lucky
 */
@Component
@RequiredArgsConstructor
public class QuotaGuard implements AiCallGuard {

    private final IAiQuotaService quotaService;

    @Override
    public void beforeCall(AiCallContext context) {
        quotaService.assertAvailable(context.userId(), context.deptId());
    }

}
