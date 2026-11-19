package com.lucky.ai.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import com.lucky.ai.domain.AiTool;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 工具业务对象 ai_tool
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiTool.class, reverseConvertGenerate = false)
public class AiToolBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 工具ID
     */
    private Long toolId;

    /**
     * 工具编码，模型可见的函数名
     */
    @NotBlank(message = "工具编码不能为空")
    @Size(max = 64, message = "工具编码不能超过{max}个字符")
    private String toolCode;

    /**
     * 工具名称
     */
    @NotBlank(message = "工具名称不能为空")
    @Size(max = 128, message = "工具名称不能超过{max}个字符")
    private String toolName;

    /**
     * 类型（local/http/mcp）
     */
    private String toolType;

    /**
     * 工具描述，直接影响模型调用准确率
     */
    @NotBlank(message = "工具描述不能为空")
    @Size(max = 1000, message = "工具描述不能超过{max}个字符")
    private String description;

    /**
     * 参数定义（简化 JSON 数组）
     */
    private String paramsSchema;

    /**
     * 调用配置（http: url/method/headers/body）
     */
    private String config;

    /**
     * 所需权限标识
     */
    private String permission;

    /**
     * 风险等级（low/medium/high）
     */
    private String riskLevel;

    /**
     * 状态（0正常 1停用）
     */
    private String status;

    /**
     * 备注
     */
    private String remark;

}
