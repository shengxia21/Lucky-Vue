package com.lucky.ai.service;

import com.lucky.ai.domain.query.AiOverviewQuery;
import com.lucky.ai.domain.vo.overview.AiOverviewDashboardVo;
import com.lucky.ai.domain.vo.overview.AiOverviewSummaryVo;

/**
 * AI 运营概览服务
 * <p>
 * 首页只取轻量摘要，详细图表在运营概览页按时间范围聚合。
 *
 * @author lucky
 */
public interface IAiOverviewService {

    /**
     * 查询首页摘要
     *
     * @return 近 7 天指标、待办计数、全局配额与能力入口状态
     */
    AiOverviewSummaryVo summary();

    /**
     * 查询运营概览数据
     *
     * @param query 时间范围与分桶粒度
     * @return 概览页各区块数据
     */
    AiOverviewDashboardVo dashboard(AiOverviewQuery query);

}
