package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiEvalDataset;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 评测数据集视图对象 ai_eval_dataset
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiEvalDataset.class)
public class AiEvalDatasetVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 数据集ID
     */
    private Long datasetId;

    /**
     * 数据集名称
     */
    private String datasetName;

    /**
     * 描述
     */
    private String description;

    /**
     * 评测目标（agent/rag/chat）
     */
    private String targetType;

    /**
     * 被测智能体ID
     */
    private Long agentId;

    /**
     * 被测知识库ID
     */
    private Long kbId;

    /**
     * 被测场景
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

    /**
     * 用例数量
     */
    private Integer caseCount;

    /**
     * 被测对象名称（智能体名称或知识库名称），便于页面直接展示；通用对话或对象已删除时为空
     */
    private String targetName;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
