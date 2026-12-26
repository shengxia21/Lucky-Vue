package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.query.AiOverviewQuery;
import com.lucky.ai.domain.vo.overview.AiOverviewDashboardVo;
import com.lucky.ai.domain.vo.overview.AiOverviewSummaryVo;
import com.lucky.ai.service.IAiOverviewService;
import com.lucky.common.core.domain.R;
import com.lucky.common.web.core.BaseController;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 运营概览
 * <p>
 * 首页取轻量摘要，概览页按时间范围取完整图表数据；聚合口径与各明细页保持一致。
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/overview")
public class AiOverviewController extends BaseController {

    private final IAiOverviewService overviewService;

    /**
     * 首页 AI 运行摘要
     */
    @SaCheckPermission("ai:overview:list")
    @GetMapping("/summary")
    public R<AiOverviewSummaryVo> summary(@RequestParam(required = false) String source) {
        return R.ok(overviewService.summary(source));
    }

    /**
     * 运营概览图表数据
     */
    @SaCheckPermission("ai:overview:list")
    @GetMapping("/dashboard")
    public R<AiOverviewDashboardVo> dashboard(AiOverviewQuery query) {
        return R.ok(overviewService.dashboard(query));
    }

}
