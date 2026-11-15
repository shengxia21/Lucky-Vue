package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiTool;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 工具视图对象 ai_tool
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiTool.class)
public class AiToolVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 工具ID
     */
    private Long toolId;

    /**
     * 工具编码，模型可见的函数名
     */
    private String toolCode;

    /**
     * 工具名称
     */
    private String toolName;

    /**
     * 类型（local/http/mcp）
     */
    private String toolType;

    /**
     * 工具描述，直接影响模型调用准确率
     */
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

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
