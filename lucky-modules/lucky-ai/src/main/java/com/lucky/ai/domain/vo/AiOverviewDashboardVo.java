package com.lucky.ai.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * AI 运营概览数据
 * <p>
 * 概览页按当前时间范围一次取回指标卡、趋势、分布、配额、审批、知识库与评测数据，
 * 每块都提供下钻所需的键（场景、模型、状态），明细仍在各自的业务页面查看。
 *
 * @author lucky
 */
@Data
public class AiOverviewDashboardVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 实际生效的流量口径（prod / eval / all）
     */
    private String source;

    /**
     * 当前时间范围的汇总指标
     */
    private Metric metrics = new Metric();

    /**
     * 调用趋势，按小时或按天分桶
     */
    private List<TrendPoint> trend = new ArrayList<>();

    /**
     * 场景分布
     */
    private List<Distribution> scenes = new ArrayList<>();

    /**
     * 模型分布
     */
    private List<Distribution> models = new ArrayList<>();

    /**
     * 工具调用/审批状态分布
     */
    private List<Distribution> approvalStatus = new ArrayList<>();

    /**
     * 文档解析状态分布
     */
    private List<DocumentStatus> docParseStatus = new ArrayList<>();

    /**
     * 全局配额使用情况
     */
    private List<QuotaUsage> quotas = new ArrayList<>();

    /**
     * 评测质量按天趋势
     */
    private List<EvalDailyPoint> evalTrend = new ArrayList<>();

    /**
     * 用户消耗排行
     */
    private List<Ranking> userRanking = new ArrayList<>();

    /**
     * 失败原因排行
     */
    private List<FailureReason> failureReasons = new ArrayList<>();

    /**
     * 待审批数量（全量口径，不受时间范围与流量口径筛选影响）
     */
    private long pendingApprovals;

    /**
     * 文档总数（全量口径，与文档列表的解析状态分布一致）
     */
    private long documentCount;

    /**
     * 分片总数（全量口径，与文档列表的解析状态分布一致）
     */
    private long chunkCount;

    /**
     * 指标卡
     */
    @Data
    public static class Metric implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 调用总数
         */
        private long calls;

        /**
         * 成功率（百分比，四舍五入取整）
         */
        private int successRate;

        /**
         * Token 用量
         */
        private long tokens;

        /**
         * 成本（元）
         */
        private BigDecimal cost = BigDecimal.ZERO;

        /**
         * 平均耗时（毫秒）
         */
        private long avgLatency;

    }

    /**
     * 趋势数据点
     */
    @Data
    public static class TrendPoint implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 时间桶
         */
        private String bucket;

        /**
         * 调用数
         */
        private long calls;

        /**
         * 成功数
         */
        private long successCalls;

        /**
         * Token 用量
         */
        private long tokens;

        /**
         * 成本（元）
         */
        private BigDecimal cost = BigDecimal.ZERO;

    }

    /**
     * 通用分布项
     */
    @Data
    public static class Distribution implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 分组键（场景/模型/状态）
         */
        private String key;

        /**
         * 展示名称
         */
        private String label;

        /**
         * 数量
         */
        private long count;

        /**
         * Token 用量，仅场景与模型分布使用
         */
        private long tokens;

        /**
         * 成本（元），仅场景与模型分布使用
         */
        private BigDecimal cost = BigDecimal.ZERO;

    }

    /**
     * 文档解析状态分布
     */
    @Data
    public static class DocumentStatus implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 解析状态（0待解析 1解析中 2成功 3失败）
         */
        private String status;

        /**
         * 展示名称
         */
        private String label;

        /**
         * 文档数
         */
        private long docCount;

        /**
         * 分片数
         */
        private long chunkCount;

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
     * 评测质量按天趋势点
     */
    @Data
    public static class EvalDailyPoint implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 日期，格式 yyyy-MM-dd
         */
        private String bucket;

        /**
         * 当日已完成批次的平均通过率（百分比）
         */
        private BigDecimal passRate;

        /**
         * 当日已完成批次的平均引用命中率（百分比），无样本时为空
         */
        private BigDecimal docHitRate;

        /**
         * 当日已完成批次数量
         */
        private long runCount;

    }

    /**
     * 用户消耗排行项
     */
    @Data
    public static class Ranking implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 用户ID
         */
        private Long userId;

        /**
         * 用户昵称，系统调用或用户已删除时为空
         */
        private String userName;

        /**
         * 调用数
         */
        private long calls;

        /**
         * Token 用量
         */
        private long tokens;

        /**
         * 成本（元）
         */
        private BigDecimal cost = BigDecimal.ZERO;

    }

    /**
     * 失败原因排行项
     */
    @Data
    public static class FailureReason implements Serializable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 失败原因（已截断）
         */
        private String reason;

        /**
         * 出现次数
         */
        private long count;

    }

}
