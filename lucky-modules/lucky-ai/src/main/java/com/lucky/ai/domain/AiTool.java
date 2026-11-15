package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 工具 ai_tool
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_tool")
public class AiTool extends BaseEntity {

    /**
     * 工具ID
     */
    @TableId(value = "tool_id")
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

}
