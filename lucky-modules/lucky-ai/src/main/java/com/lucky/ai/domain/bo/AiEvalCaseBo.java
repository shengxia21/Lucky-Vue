package com.lucky.ai.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import com.lucky.ai.domain.AiEvalCase;
import com.lucky.common.core.validate.AddGroup;
import com.lucky.common.core.validate.EditGroup;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 评测用例业务对象 ai_eval_case
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiEvalCase.class, reverseConvertGenerate = false)
public class AiEvalCaseBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 用例ID，新增时为空
     */
    @NotNull(message = "用例ID不能为空", groups = EditGroup.class)
    private Long caseId;

    /**
     * 所属数据集ID
     */
    @NotNull(message = "数据集不能为空", groups = {AddGroup.class, EditGroup.class})
    private Long datasetId;

    /**
     * 问题
     */
    @NotBlank(message = "问题不能为空", groups = {AddGroup.class, EditGroup.class})
    @Size(max = 1000, message = "问题不能超过{max}个字符", groups = {AddGroup.class, EditGroup.class})
    private String question;

    /**
     * 参考答案，仅供人工比对，不参与自动评分
     */
    private String referenceAnswer;

    /**
     * 期望关键词，英文逗号分隔，全部命中才通过
     */
    private String expectKeywords;

    /**
     * 禁止关键词，英文逗号分隔，命中任一即不通过
     */
    private String forbidKeywords;

    /**
     * 期望命中的文档ID，英文逗号分隔，命中任一即通过该维度
     */
    private String expectDocIds;

    /**
     * 排序，按升序逐条执行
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
