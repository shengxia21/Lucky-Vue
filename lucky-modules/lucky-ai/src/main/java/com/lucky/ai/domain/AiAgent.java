package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 智能体 ai_agent
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_agent")
public class AiAgent extends BaseEntity {

    /**
     * 智能体ID
     */
    @TableId(value = "agent_id")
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
     * <p>
     * 更新时不能跳过 null：清空「指定模型」就是把路由权交回场景，跳过 null 会让页面看着清空了、库里还是旧模型。
     */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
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

}
