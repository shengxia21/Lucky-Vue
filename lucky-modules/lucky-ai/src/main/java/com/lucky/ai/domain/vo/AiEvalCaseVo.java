package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiEvalCase;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 评测用例视图对象 ai_eval_case
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiEvalCase.class)
public class AiEvalCaseVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 用例ID
     */
    private Long caseId;

    /**
     * 所属数据集ID
     */
    private Long datasetId;

    /**
     * 问题
     */
    private String question;

    /**
     * 参考答案，仅供人工比对
     */
    private String referenceAnswer;

    /**
     * 期望关键词，英文逗号分隔
     */
    private String expectKeywords;

    /**
     * 禁止关键词，英文逗号分隔
     */
    private String forbidKeywords;

    /**
     * 期望命中的文档ID，英文逗号分隔
     */
    private String expectDocIds;

    /**
     * 排序
     */
    private Integer sortOrder;

    /**
     * 状态（0正常 1停用）
     */
    private String status;

    /**
     * 备注
     */
    private String remark;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
