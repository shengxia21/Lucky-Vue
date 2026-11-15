package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiAgent;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 智能体视图对象 ai_agent
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiAgent.class)
public class AiAgentVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 智能体ID
     */
    private Long agentId;

    /**
     * 智能体编码
     */
    private String agentCode;

    /**
     * 智能体名称
     */
    private String agentName;

    /**
     * 描述
     */
    private String description;

    /**
     * 系统提示词
     */
    private String systemPrompt;

    /**
     * 指定模型ID，为空时按场景路由
     */
    private Long modelId;

    /**
     * 场景标识
     */
    private String scene;

    /**
     * 关联知识库ID，英文逗号分隔
     */
    private String kbIds;

    /**
     * 关联工具ID，英文逗号分隔
     */
    private String toolIds;

    /**
     * 关联MCP服务ID，英文逗号分隔
     */
    private String mcpServerIds;

    /**
     * 最大工具调用轮数
     */
    private Integer maxSteps;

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
