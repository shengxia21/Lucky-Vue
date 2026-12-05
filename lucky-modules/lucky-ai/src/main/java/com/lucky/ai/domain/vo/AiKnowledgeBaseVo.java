package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiKnowledgeBase;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 知识库视图对象 ai_knowledge_base
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiKnowledgeBase.class)
public class AiKnowledgeBaseVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 知识库ID
     */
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
     * 向量模型名称
     */
    private String embeddingModelName;

    /**
     * 向量维度，建库时从向量模型快照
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

    /**
     * 文档数量
     */
    private Integer docCount;

    /**
     * 是否配置了资源授权
     * <p>
     * false 表示未限制，所有通过可见范围的人在消费侧都能使用；
     * true 表示还叠加了角色/用户维度的限制。与 {@code scopeType} 是两道独立的闸门，取交集。
     */
    private Boolean grantRestricted;

    /**
     * 已授权的角色/用户数量
     */
    private Integer grantCount;

    /**
     * 当前账号是否获得了该知识库的使用授权
     * <p>
     * 管理列表不按授权过滤，授权只约束使用面。把结论随行带出来，
     * 页面才能区分「能管理但没被授权使用」的知识库，检索测试这类使用侧操作也据此隐藏入口。
     */
    private Boolean granted;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
