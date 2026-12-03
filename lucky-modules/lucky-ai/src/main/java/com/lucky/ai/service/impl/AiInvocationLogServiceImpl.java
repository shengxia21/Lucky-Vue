package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiInvocationLog;
import com.lucky.ai.domain.bo.AiInvocationLogBo;
import com.lucky.ai.domain.vo.AiInvocationLogVo;
import com.lucky.ai.enums.AiInvocationStatus;
import com.lucky.ai.mapper.AiInvocationLogMapper;
import com.lucky.ai.quota.ModelPriceCache;
import com.lucky.ai.service.IAiInvocationLogService;
import com.lucky.common.ai.model.AiUsage;
import com.lucky.common.ai.spi.AiUsageSink;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * AI 调用日志服务实现
 * <p>
 * 同时实现 {@link AiUsageSink}，作为网关的用量采集端。写入失败只记日志，不影响业务。
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class AiInvocationLogServiceImpl implements IAiInvocationLogService, AiUsageSink {

    private static final int ERROR_MSG_MAX_LENGTH = 1000;

    private final AiInvocationLogMapper logMapper;
    private final ModelPriceCache modelPriceCache;

    @Override
    public void accept(AiUsage usage) {
        try {
            AiInvocationLog entity = new AiInvocationLog();
            entity.setTraceId(usage.traceId());
            entity.setScene(usage.scene());
            entity.setUserId(usage.userId());
            entity.setDeptId(usage.deptId());
            entity.setProviderId(usage.providerId());
            entity.setModelId(usage.modelId());
            entity.setModelKey(usage.modelKey());
            entity.setPromptTokens(usage.promptTokens());
            entity.setCompletionTokens(usage.completionTokens());
            entity.setTotalTokens(usage.totalTokens());
            // 成本随日志一起落库：审计页能看到单次花费，评测也能按 traceId 汇出单条用例的成本
            entity.setCost(modelPriceCache.cost(usage.modelId(), usage.promptTokens(), usage.completionTokens()));
            entity.setLatencyMs(usage.latencyMs());
            entity.setStatus(AiInvocationStatus.of(usage.success()).getCode());
            entity.setErrorMsg(truncate(usage.errorMsg()));
            entity.setCreateTime(LocalDateTime.now());
            logMapper.insert(entity);
        } catch (Exception e) {
            log.error("AI 调用日志写入失败，traceId={}", usage.traceId(), e);
        }
    }

    @Override
    public PageResult<AiInvocationLogVo> queryPage(AiInvocationLogBo bo, PageQuery pageQuery) {
        Page<AiInvocationLogVo> page = logMapper.selectPageLogList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public Map<String, Object> statistics(AiInvocationLogBo bo) {
        return logMapper.selectStatistics(bo);
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= ERROR_MSG_MAX_LENGTH ? value : value.substring(0, ERROR_MSG_MAX_LENGTH);
    }

}
