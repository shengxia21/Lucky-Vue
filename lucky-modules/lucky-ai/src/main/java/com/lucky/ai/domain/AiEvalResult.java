package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 评测结果明细 ai_eval_result
 * <p>
 * 保存问题与回答快照，保证即使用例被修改，历史结果依然可回溯。
 *
 * @author lucky
 */
@Data
@TableName("ai_eval_result")
public class AiEvalResult implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 结果ID
     */
    @TableId(value = "result_id")
    private Long resultId;

    /**
     * 批次ID
     */
    private Long runId;

    /**
     * 用例ID
     */
    private Long caseId;

    /**
     * 问题快照
     */
    private String question;

    /**
     * 模型回答
     */
    private String answer;

    /**
     * 引用摘要（文档ID与名称）
     */
    private String referencesInfo;

    /**
     * 是否通过（1通过 0未通过）
     */
    private String passed;

    /**
     * 得分（0-100）
     */
    private BigDecimal score;

    /**
     * 命中关键词
     */
    private String hitKeywords;

    /**
     * 未命中关键词
     */
    private String missKeywords;

    /**
     * 命中的禁止词
     */
    private String forbidHits;

    /**
     * 命中的期望文档ID
     */
    private String hitDocIds;

    /**
     * 耗时（毫秒）
     */
    private Long latencyMs;

    /**
     * Token用量
     */
    private Integer totalTokens;

    /**
     * 本条成本（元）
     */
    private BigDecimal cost;

    /**
     * 失败原因，单条执行异常时写入
     */
    private String errorMsg;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
