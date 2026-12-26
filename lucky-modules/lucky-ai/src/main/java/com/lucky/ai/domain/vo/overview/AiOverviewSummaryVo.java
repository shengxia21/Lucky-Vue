package com.lucky.ai.domain.vo.overview;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 首页 AI 运行摘要
 * <p>
 * 只承载首页需要的轻量指标：近 7 天调用概览、待办计数、全局配额与能力入口状态，
 * 详细图表放到运营概览页，避免首页一次拉取全量聚合数据。
 *
 * @author lucky
 */
@Data
public class AiOverviewSummaryVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 实际生效的流量口径（prod / eval / all）
     */
    private String source;

    /**
     * 近 7 天调用总数
     */
    private long calls;

    /**
     * 成功率（百分比，四舍五入取整）
     */
    private int successRate;

    /**
     * 近 7 天 Token 用量
     */
    private long tokens;

    /**
     * 近 7 天成本（元）
     */
    private BigDecimal cost = BigDecimal.ZERO;

    /**
     * 近 7 天调用趋势，按天分桶
     */
    private List<TrendPoint> trend = new ArrayList<>();

    /**
     * 当前数据范围内待审批的工具调用数量
     */
    private long pendingApprovals;

    /**
     * 解析失败的文档数量
     */
    private long failedDocuments;

    /**
     * 全局配额使用情况，未配置时为 null
     */
    private QuotaUsage quota;

    /**
     * 平台能力入口状态
     */
    private Capability capability = new Capability();

    /**
     * 趋势数据点
     */
    @Data
    public static class TrendPoint implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 时间桶，天粒度格式为 yyyy-MM-dd
         */
        private String bucket;

        /**
         * 调用数
         */
        private long calls;

        /**
         * Token 用量
         */
        private long tokens;

    }

    /**
     * 配额使用情况
     */
    @Data
    public static class QuotaUsage implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 主体类型（global/dept/user）
         */
        private String subjectType;

        /**
         * 统计周期（daily/monthly）
         */
        private String period;

        /**
         * Token 限额，0 表示不限
         */
        private long tokenLimit;

        /**
         * 已用 Token
         */
        private long usedTokens;

        /**
         * 金额限额（元），0 表示不限
         */
        private BigDecimal costLimit = BigDecimal.ZERO;

        /**
         * 已用金额（元）
         */
        private BigDecimal usedCost = BigDecimal.ZERO;

    }

    /**
     * 平台能力计数
     */
    @Data
    public static class Capability implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 启用中的厂商数
         */
        private long providerCount;

        /**
         * 启用中的模型数
         */
        private long modelCount;

        /**
         * 启用中的知识库数
         */
        private long knowledgeBaseCount;

        /**
         * 启用中的智能体数
         */
        private long agentCount;

    }

}
