package com.lucky.ai.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import com.lucky.ai.domain.AiAgent;
import com.lucky.common.core.validate.AddGroup;
import com.lucky.common.core.validate.EditGroup;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 智能体业务对象 ai_agent
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiAgent.class, reverseConvertGenerate = false)
public class AiAgentBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 智能体ID
     */
    @NotNull(message = "智能体ID不能为空", groups = EditGroup.class)
    private Long agentId;

    /**
     * 智能体编码
     */
    @NotBlank(message = "智能体编码不能为空", groups = {AddGroup.class, EditGroup.class})
    @Size(max = 64, message = "智能体编码不能超过{max}个字符", groups = {AddGroup.class, EditGroup.class})
    private String agentCode;

    /**
     * 智能体名称
     */
    @NotBlank(message = "智能体名称不能为空", groups = {AddGroup.class, EditGroup.class})
    private String agentName;

    /**
     * 描述
     */
    private String description;

    /**
     * 系统提示词
     */
    @NotBlank(message = "系统提示词不能为空", groups = {AddGroup.class, EditGroup.class})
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
    @Min(value = 1, message = "最大工具调用轮数不能小于{value}", groups = {AddGroup.class, EditGroup.class})
    @Max(value = 20, message = "最大工具调用轮数不能大于{value}", groups = {AddGroup.class, EditGroup.class})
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
