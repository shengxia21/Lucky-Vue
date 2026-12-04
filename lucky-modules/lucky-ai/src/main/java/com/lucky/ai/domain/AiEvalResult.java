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
     * 期望关键词快照
     * <p>
     * 判定标准必须和结果一起留档：用例后来改过关键词，历史明细仍要能解释「当时为什么没过」。
     */
    private String expectKeywords;

    /**
     * 禁止词快照
     */
    private String forbidKeywords;

    /**
     * 期望文档ID快照
     */
    private String expectDocIds;

    /**
     * 期望文档名称快照，与期望文档ID同序；文档被删除后明细仍可读
     */
    private String expectDocNames;

    /**
     * 参考答案快照，仅供人工比对
     */
    private String referenceAnswer;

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
