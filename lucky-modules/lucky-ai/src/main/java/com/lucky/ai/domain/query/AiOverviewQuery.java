package com.lucky.ai.domain.query;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 运营概览查询对象
 * <p>
 * 时间范围由前端换算成 {@code yyyy-MM-dd HH:mm:ss} 文本传入，后端统一解析并限制最大跨度，
 * 避免误传过大范围导致聚合查询扫全表。
 *
 * @author lucky
 */
@Data
public class AiOverviewQuery implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 起始时间，格式 yyyy-MM-dd HH:mm:ss
     */
    private String beginTime;

    /**
     * 结束时间，格式 yyyy-MM-dd HH:mm:ss
     */
    private String endTime;

    /**
     * 分桶粒度（hour/day），为空时按时间跨度自动选择
     */
    private String granularity;

    /**
     * 流量口径：prod（默认，生产流量，排除评测）/ eval（仅评测）/ all（全部）
     */
    private String source;

}
