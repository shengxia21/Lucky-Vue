package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiEvalRun;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 评测运行批次视图对象 ai_eval_run
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiEvalRun.class)
public class AiEvalRunVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 批次ID
     */
    private Long runId;

    /**
     * 数据集ID
     */
    private Long datasetId;

    /**
     * 数据集名称快照
     */
    private String datasetName;

    /**
     * 评测目标快照
     */
    private String targetType;

    /**
     * 用例总数
     */
    private Integer totalCount;

    /**
     * 通过数
     */
    private Integer passCount;

    /**
     * 失败数
     */
    private Integer failCount;

    /**
     * 通过率（百分比）
     */
    private BigDecimal passRate;

    /**
     * 平均耗时（毫秒）
     */
    private Long avgLatencyMs;

    /**
     * 累计Token用量
     */
    private Long totalTokens;

    /**
     * 累计成本（元）
     */
    private BigDecimal totalCost;

    /**
     * 配置了期望文档的用例数，作为引用命中率的分母
     */
    private Integer docCaseCount;

    /**
     * 引用命中期望文档的用例数
     */
    private Integer docHitCount;

    /**
     * 引用命中率（百分比），没有配置期望文档的用例时为空
     */
    private BigDecimal docHitRate;

    /**
     * 状态（running/finished/failed）
     */
    private String status;

    /**
     * 失败原因
     */
    private String errorMsg;

    /**
     * 开始时间
     */
    private LocalDateTime startTime;

    /**
     * 结束时间
     */
    private LocalDateTime endTime;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
