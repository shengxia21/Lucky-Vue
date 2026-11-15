package com.lucky.ai.agent.execute;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.lucky.ai.agent.mcp.McpClientManager;
import com.lucky.ai.constant.ToolConfigKeys;
import com.lucky.ai.domain.AiTool;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.mcp.McpToolExecutor;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.extern.slf4j.Slf4j;

/**
 * MCP 工具执行器
 * <p>
 * 与 {@link McpClientManager} 的按服务整体挂载互补：那里把某个 MCP Server 的工具全量挂上、
 * 风险统一按中风险处理；这里对应 {@code ai_tool} 中一条 type=mcp 的记录，
 * 可以针对单个工具单独配置风险等级与权限标识。
 * <p>
 * {@code config} 声明服务与工具名，工具名缺省取 {@code tool_code}：
 * <pre>
 * {"serverId": 123, "toolName": "read_file"}
 * </pre>
 *
 * @author lucky
 */
@Slf4j
public class McpServerToolExecutor implements ToolExecutor {

    private final AiTool tool;

    private final McpClientManager mcpClientManager;

    public McpServerToolExecutor(AiTool tool, McpClientManager mcpClientManager) {
        this.tool = tool;
        this.mcpClientManager = mcpClientManager;
    }

    @Override
    public String execute(ToolExecutionRequest request, Object memoryId) {
        JSONObject config = parseConfig();
        Long serverId = config.getLong(ToolConfigKeys.SERVER_ID);
        if (serverId == null) {
            throw new ServiceException("MCP 工具未配置 serverId：" + tool.getToolCode());
        }
        String toolName = config.getStr(ToolConfigKeys.TOOL_NAME);
        if (StringUtils.isBlank(toolName)) {
            toolName = tool.getToolCode();
        }
        try {
            return new McpToolExecutor(mcpClientManager.getClient(serverId), toolName).execute(request, memoryId);
        } catch (Exception e) {
            log.warn("MCP 工具调用失败 tool={} serverId={} toolName={} reason={}",
                tool.getToolCode(), serverId, toolName, e.getMessage());
            // 不再加「工具执行失败」前缀，外层 GuardedToolExecutor 会统一包装
            throw new ServiceException(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
    }

    /**
     * 解析调用配置，配置非法时直接报错，避免静默失败
     */
    private JSONObject parseConfig() {
        try {
            return JSONUtil.parseObj(StringUtils.isBlank(tool.getConfig()) ? "{}" : tool.getConfig());
        } catch (Exception e) {
            throw new ServiceException("工具配置格式非法：" + tool.getToolCode());
        }
    }

}
