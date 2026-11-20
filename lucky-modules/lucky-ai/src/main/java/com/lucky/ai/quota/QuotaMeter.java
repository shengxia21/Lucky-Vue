package com.lucky.ai.quota;

import com.lucky.ai.service.IAiQuotaService;
import com.lucky.common.ai.model.AiUsage;
import com.lucky.common.ai.spi.AiUsageSink;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 配额用量累加
 * <p>
 * 挂在网关的用量采集点，失败只记日志——计量出错不应该影响用户对话。
 * 失败调用不计费：多数厂商对失败请求不收取 Token 费用。
 *
 * @author lucky
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QuotaMeter implements AiUsageSink {

    private final IAiQuotaService quotaService;

    @Override
    public void accept(AiUsage usage) {
        if (!usage.success()) {
            return;
        }
        try {
            quotaService.accumulate(usage.userId(), usage.deptId(), usage.modelId(),
                usage.promptTokens(), usage.completionTokens());
        } catch (Exception e) {
            log.error("配额累加失败 traceId={}", usage.traceId(), e);
        }
    }

}
