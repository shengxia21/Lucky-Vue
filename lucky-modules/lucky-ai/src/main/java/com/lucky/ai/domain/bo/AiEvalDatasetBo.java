package com.lucky.ai.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import com.lucky.ai.domain.AiEvalDataset;
import com.lucky.common.core.validate.AddGroup;
import com.lucky.common.core.validate.EditGroup;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 评测数据集业务对象 ai_eval_dataset
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiEvalDataset.class, reverseConvertGenerate = false)
public class AiEvalDatasetBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 数据集ID，新增时为空
     */
    @NotNull(message = "数据集ID不能为空", groups = EditGroup.class)
    private Long datasetId;

    /**
     * 数据集名称
     */
    @NotBlank(message = "数据集名称不能为空", groups = {AddGroup.class, EditGroup.class})
    @Size(max = 128, message = "数据集名称不能超过{max}个字符", groups = {AddGroup.class, EditGroup.class})
    private String datasetName;

    /**
     * 描述
     */
    private String description;

    /**
     * 评测目标（agent/rag/chat），与字典 ai_eval_target 对应
     */
    @NotBlank(message = "评测目标不能为空", groups = {AddGroup.class, EditGroup.class})
    private String targetType;

    /**
     * 被测智能体ID，目标为 agent 时必填
     */
    private Long agentId;

    /**
     * 被测知识库ID，目标为 rag 时必填
     */
    private Long kbId;

    /**
     * 被测场景，为空时执行阶段按目标类型取默认场景
     */
    private String scene;

    /**
     * 状态（0正常 1停用）
     */
    private String status;

    /**
     * 备注
     */
    private String remark;

}
