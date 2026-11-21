package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 评测数据集 ai_eval_dataset
 * <p>
 * 数据集绑定被测目标（智能体 / 知识库 / 场景），这样同一批用例可以随配置变化反复回归，
 * 而不是每次手工去点页面。
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_eval_dataset")
public class AiEvalDataset extends BaseEntity {

    /**
     * 数据集ID
     */
    @TableId(value = "dataset_id")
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

}
