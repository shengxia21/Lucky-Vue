package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiInvocationLogBo;
import com.lucky.ai.domain.vo.AiInvocationLogVo;
import com.lucky.ai.domain.vo.AiInvocationStatisticsVo;
import com.lucky.ai.service.IAiInvocationLogService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.domain.R;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 调用日志查询
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/log")
public class AiInvocationLogController {

    private final IAiInvocationLogService logService;

    /**
     * 分页查询调用日志
     */
    @SaCheckPermission("ai:log:list")
    @GetMapping("/list")
    public R<PageResult<AiInvocationLogVo>> list(AiInvocationLogBo bo, PageQuery pageQuery) {
        return R.ok(logService.queryPage(bo, pageQuery));
    }

    /**
     * 汇总当前筛选条件下的调用情况
     */
    @SaCheckPermission("ai:log:list")
    @GetMapping("/statistics")
    public R<AiInvocationStatisticsVo> statistics(AiInvocationLogBo bo) {
        return R.ok(logService.statistics(bo));
    }

}
