package com.lucky.ai.agent.assemble;

import cn.dev33.satoken.stp.StpUtil;
import com.lucky.ai.agent.execute.GuardedToolExecutor;
import com.lucky.ai.agent.execute.HttpToolExecutor;
import com.lucky.ai.agent.execute.LocalToolExecutor;
import com.lucky.ai.agent.execute.McpServerToolExecutor;
import com.lucky.ai.agent.mcp.McpClientManager;
import com.lucky.ai.domain.AiTool;
import com.lucky.ai.enums.ToolRiskLevel;
import com.lucky.ai.enums.ToolType;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import com.lucky.ai.mapper.AiToolMapper;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.satoken.utils.LoginHelper;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 工具装配器
 * <p>
 * 把数据库中的工具配置装配成模型可调用的工具集合。
 * 没有权限的工具不会出现在列表里——模型看不见，自然也不会调用，
 * 比执行时再拒绝更安全，也更省 Token。
 * <p>
 * 执行器按工具的接入方式分派：http 走 {@link HttpToolExecutor}，
 * local 走 {@link LocalToolExecutor}（本地 Bean 反射），mcp 走 {@link McpServerToolExecutor}。
 *
 * @author lucky
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ToolAssembler {

    private final AiToolMapper toolMapper;
    private final AiToolInvocationMapper invocationMapper;
    private final McpClientManager mcpClientManager;
    private final ApplicationContext applicationContext;

    /**
     * 按工具ID装配
     *
     * @param toolIds 工具ID列表
     * @return 工具规格到执行器的映射
     */
    public Map<ToolSpecification, ToolExecutor> assemble(List<Long> toolIds) {
        if (toolIds == null || toolIds.isEmpty()) {
            return Map.of();
        }
        List<AiTool> tools = toolMapper.selectEnabledByIds(toolIds);
        Map<ToolSpecification, ToolExecutor> result = new LinkedHashMap<>();
        for (AiTool tool : tools) {
            if (!permitted(tool)) {
                log.debug("当前用户无工具权限，已过滤：{}", tool.getToolCode());
                continue;
            }
            ToolType toolType = ToolType.ofNullable(tool.getToolType());
            if (toolType == null) {
                log.warn("工具接入方式无法识别，已跳过：{} type={}", tool.getToolCode(), tool.getToolType());
                continue;
            }
            ToolRiskLevel riskLevel = ToolRiskLevel.ofNullable(tool.getRiskLevel());
            if (riskLevel == null) {
                riskLevel = ToolRiskLevel.LOW;
            }
            ToolExecutor delegate = createDelegate(tool, toolType);
            ToolExecutor guarded = new GuardedToolExecutor(tool, delegate, riskLevel, invocationMapper);
            result.put(ToolSpecBuilder.build(tool), guarded);
        }
        return result;
    }

    /**
     * 按接入方式选择执行器
     */
    private ToolExecutor createDelegate(AiTool tool, ToolType toolType) {
        return switch (toolType) {
            case LOCAL -> new LocalToolExecutor(tool, applicationContext);
            case MCP -> new McpServerToolExecutor(tool, mcpClientManager);
            case HTTP -> new HttpToolExecutor(tool);
        };
    }

    /**
     * 判断当前用户是否有权使用该工具
     */
    private boolean permitted(AiTool tool) {
        if (StringUtils.isBlank(tool.getPermission())) {
            return true;
        }
        try {
            if (LoginHelper.isSuperAdmin()) {
                return true;
            }
            return StpUtil.hasPermission(tool.getPermission());
        } catch (Exception e) {
            // 无登录上下文时按无权限处理，避免越权
            return false;
        }
    }

}
