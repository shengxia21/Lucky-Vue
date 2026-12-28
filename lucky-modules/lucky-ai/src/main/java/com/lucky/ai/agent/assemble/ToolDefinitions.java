package com.lucky.ai.agent.assemble;

import com.lucky.ai.domain.AiTool;
import com.lucky.common.agent.tool.ToolDefinition;

/**
 * 工具定义转换
 * <p>
 * 把 {@code ai_tool} 实体翻译成内核中立的 {@link ToolDefinition}，
 * 让执行器与规格构建器不依赖持久化实体。
 *
 * @author lucky
 */
public final class ToolDefinitions {

    private ToolDefinitions() {
    }

    /**
     * 实体转工具定义
     *
     * @param tool 工具实体
     */
    public static ToolDefinition of(AiTool tool) {
        return new ToolDefinition(
            tool.getToolCode(),
            tool.getToolName(),
            tool.getToolType(),
            tool.getDescription(),
            tool.getParamsSchema(),
            tool.getConfig()
        );
    }

}
