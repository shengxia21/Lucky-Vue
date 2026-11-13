package com.lucky.ai.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import com.lucky.ai.domain.AiKnowledgeBase;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 知识库业务对象 ai_knowledge_base
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiKnowledgeBase.class, reverseConvertGenerate = false)
public class AiKnowledgeBaseBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 知识库ID
     */
    private Long kbId;

    /**
     * 知识库名称
     */
    @NotBlank(message = "知识库名称不能为空")
    @Size(max = 128, message = "知识库名称不能超过{max}个字符")
    private String kbName;

    /**
     * 向量模型ID
     */
    @NotNull(message = "向量模型不能为空")
    private Long embeddingModelId;

    /**
     * 分片长度
     */
    @Min(value = 100, message = "分片长度不能小于100")
    private Integer chunkSize;

    /**
     * 分片重叠长度
     */
    @Min(value = 0, message = "重叠长度不能为负数")
    private Integer chunkOverlap;

    /**
     * 召回数量
     */
    @Min(value = 1, message = "召回数量不能小于1")
    private Integer topK;

    /**
     * 可见范围（0全员 1指定部门 2仅创建人），与字典 ai_kb_scope_type 对应
     */
    @Pattern(regexp = "^[012]$", message = "可见范围取值非法")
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
