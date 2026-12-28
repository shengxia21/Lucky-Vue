package com.lucky.ai.quota;

import com.lucky.ai.api.AiScenes;
import com.lucky.ai.service.IAiQuotaService;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.spi.AiCallGuard;
import com.lucky.ai.config.ConditionalOnAiEnabled;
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
@ConditionalOnAiEnabled
@Component
@RequiredArgsConstructor
public class QuotaGuard implements AiCallGuard {

    private final IAiQuotaService quotaService;

    @Override
    public void beforeCall(AiCallContext context) {
        // 评测流量与生产流量隔离：评测不占用生产配额，也不受生产配额拦截
        if (context != null && AiScenes.isEval(context.scene())) {
            return;
        }
        // 上下文缺失时没有用户与部门可比，但全局配额仍然生效：
        // 后台索引、系统任务等无身份调用同样要受额度约束
        if (context == null) {
            quotaService.assertAvailable(null, null);
            return;
        }
        // 带 traceId 的调用会在校验时原子预扣一笔估算用量，结束时释放或按实际用量结算，
        // 避免多个并发请求同时读到「还有额度」而一起穿透上限
        quotaService.assertAvailable(context.userId(), context.deptId(), context.traceId());
    }

    @Override
    public void afterCall(AiCallContext context, boolean success) {
        if (success) {
            // 成功调用已由用量采集按实际用量结算并清除预扣；
            // 这里再按 traceId 释放，会把同一链路上后续调用（如智能体下一轮）的预扣一并删掉
            return;
        }
        // 失败、取消或异常路径兜底释放预扣
        if (context == null || AiScenes.isEval(context.scene())) {
            return;
        }
        if (context.traceId() != null && !context.traceId().isBlank()) {
            quotaService.release(context.traceId());
        }
    }

}
