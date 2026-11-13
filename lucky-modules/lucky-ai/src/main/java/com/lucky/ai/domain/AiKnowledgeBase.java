package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 知识库 ai_knowledge_base
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_knowledge_base")
public class AiKnowledgeBase extends BaseEntity {

    /**
     * 知识库ID
     */
    @TableId(value = "kb_id")
    private Long kbId;

    /**
     * 知识库名称
     */
    private String kbName;

    /**
     * 向量模型ID
     */
    private Long embeddingModelId;

    /**
     * 向量维度
     */
    private Integer dimension;

    /**
     * 分片长度
     */
    private Integer chunkSize;

    /**
     * 分片重叠长度
     */
    private Integer chunkOverlap;

    /**
     * 召回数量
     */
    private Integer topK;

    /**
     * 可见范围（0全员 1指定部门 2仅创建人）
     */
    private String scopeType;

    /**
     * 可见部门ID，英文逗号分隔
     */
    private String deptIds;

    /**
     * 状态（0正常 1停用）
     */
    private String status;

    /**
     * 备注
     */
    private String remark;

}
