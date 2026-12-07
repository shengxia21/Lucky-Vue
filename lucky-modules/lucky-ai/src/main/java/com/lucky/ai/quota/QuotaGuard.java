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
 * 用户、部门、全局三层同时校验；没有调用上下文的场景至少校验全局配额。
 *
 * @author lucky
 */
@Component
@RequiredArgsConstructor
public class QuotaGuard implements AiCallGuard {

    private final IAiQuotaService quotaService;

    @Override
    public void beforeCall(AiCallContext context) {
        // 上下文缺失时没有用户与部门可比，但全局配额仍然生效：
        // 后台索引、系统任务等无身份调用同样要受额度约束
        if (context == null) {
            quotaService.assertAvailable(null, null);
            return;
        }
        quotaService.assertAvailable(context.userId(), context.deptId());
    }

}
