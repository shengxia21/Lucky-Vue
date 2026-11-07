package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiInvocationLog;
import com.lucky.ai.domain.bo.AiInvocationLogBo;
import com.lucky.ai.domain.vo.AiInvocationLogVo;
import com.lucky.ai.mapper.AiInvocationLogMapper;
import com.lucky.ai.service.IAiInvocationLogService;
import com.lucky.common.ai.model.AiUsage;
import com.lucky.common.ai.spi.AiUsageSink;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.satoken.utils.LoginHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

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

    @Override
    public void accept(AiUsage usage) {
        try {
            AiInvocationLog entity = new AiInvocationLog();
            entity.setTraceId(usage.traceId());
            entity.setScene(usage.scene());
            entity.setModelId(usage.modelId());
            entity.setModelKey(usage.modelKey());
            entity.setPromptTokens(usage.promptTokens());
            entity.setCompletionTokens(usage.completionTokens());
            entity.setTotalTokens(usage.totalTokens());
            entity.setLatencyMs(usage.latencyMs());
            entity.setStatus(usage.success() ? "0" : "1");
            entity.setErrorMsg(truncate(usage.errorMsg()));
            entity.setCreateTime(LocalDateTime.now());
            if (LoginHelper.isLogin()) {
                entity.setUserId(LoginHelper.getUserId());
                entity.setDeptId(LoginHelper.getDeptId());
            }
            logMapper.insert(entity);
        } catch (Exception e) {
            log.error("AI 调用日志写入失败，traceId={}", usage.traceId(), e);
        }
    }

    @Override
    public PageResult<AiInvocationLogVo> queryPage(AiInvocationLogBo bo, PageQuery pageQuery) {
        LambdaQueryWrapper<AiInvocationLog> lqw = new LambdaQueryWrapper<AiInvocationLog>()
            .eq(StringUtils.isNotBlank(bo.getScene()), AiInvocationLog::getScene, bo.getScene())
            .eq(bo.getModelId() != null, AiInvocationLog::getModelId, bo.getModelId())
            .eq(StringUtils.isNotBlank(bo.getStatus()), AiInvocationLog::getStatus, bo.getStatus())
            .eq(StringUtils.isNotBlank(bo.getTraceId()), AiInvocationLog::getTraceId, bo.getTraceId())
            .orderByDesc(AiInvocationLog::getCreateTime);
        Page<AiInvocationLogVo> page = logMapper.selectVoPage(pageQuery.build(), lqw);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= ERROR_MSG_MAX_LENGTH ? value : value.substring(0, ERROR_MSG_MAX_LENGTH);
    }

}
