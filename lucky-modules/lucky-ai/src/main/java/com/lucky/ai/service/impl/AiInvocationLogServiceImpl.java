package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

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
import com.lucky.system.api.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AI 调用日志服务实现
 * <p>
 * 同时实现 {@link AiUsageSink}，作为网关的用量采集端。写入失败只记日志，不影响业务。
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiInvocationLogServiceImpl implements IAiInvocationLogService, AiUsageSink {

    private static final int ERROR_MSG_MAX_LENGTH = 1000;

    private final AiInvocationLogMapper logMapper;
    private final ModelPriceCache modelPriceCache;
    private final UserService userService;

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
        fillUserName(page.getRecords());
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public Map<String, Object> statistics(AiInvocationLogBo bo) {
        return logMapper.selectStatistics(bo);
    }

    /**
     * 回填用户昵称
     * <p>
     * 页面原本拿系统接口的用户列表去拼名字，而那个列表本身带数据范围（仅本人、按创建人），
     * 范围外的用户取不到名字，「用户」列就只剩一串 ID。名称改由后端按当前页的用户ID批量取，
     * 不经过系统接口的数据范围；系统调用没有用户，用户已删除时取不到昵称，都留空由页面兜底。
     */
    private void fillUserName(List<AiInvocationLogVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Set<Long> userIds = list.stream()
            .map(AiInvocationLogVo::getUserId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        if (userIds.isEmpty()) {
            return;
        }
        Map<Long, String> names = userService.selectUserNicksByIds(userIds);
        // 系统调用没有用户ID；不可变 Map 以 null 取值会抛异常，这里先判空
        list.forEach(vo -> {
            if (vo.getUserId() != null) {
                vo.setUserName(names.get(vo.getUserId()));
            }
        });
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= ERROR_MSG_MAX_LENGTH ? value : value.substring(0, ERROR_MSG_MAX_LENGTH);
    }

}
