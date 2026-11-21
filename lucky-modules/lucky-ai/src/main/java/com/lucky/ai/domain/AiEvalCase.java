package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 评测用例 ai_eval_case
 * <p>
 * 用「关键词 + 禁止词 + 期望文档」而不是纯字符串比对来判定通过：
 * 大模型的表述每次都不一样，逐字比对会把正确回答判成失败。
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_eval_case")
public class AiEvalCase extends BaseEntity {

    /**
     * 用例ID
     */
    @TableId(value = "case_id")
    private Long caseId;

    /**
     * 数据集ID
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
     * 期望关键词，英文逗号分隔，全部命中才通过
     */
    private String expectKeywords;

    /**
     * 禁止关键词，命中任一即不通过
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

}
