package com.lucky.ai.agent.assemble;

import com.lucky.ai.agent.support.ToolDefinitions;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.stp.StpUtil;
import com.lucky.ai.agent.execute.GuardedToolExecutor;
import com.lucky.ai.agent.execute.ToolExecutorFactory;
import com.lucky.ai.domain.AiTool;
import com.lucky.ai.enums.ToolRiskLevel;
import com.lucky.ai.enums.ToolType;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import com.lucky.ai.mapper.AiToolMapper;
import com.lucky.ai.context.AiUserContext;
import com.lucky.common.agent.tool.ToolDefinition;
import com.lucky.common.agent.tool.ToolSpecBuilder;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.satoken.utils.LoginHelper;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
 * 执行器由 {@link ToolExecutorFactory} 按接入方式创建，这里只负责权限过滤与风险包装。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Service
@RequiredArgsConstructor
public class ToolAssembler {

    private final AiToolMapper toolMapper;
    private final AiToolInvocationMapper invocationMapper;
    private final ToolExecutorFactory toolExecutorFactory;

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
            if (ToolType.ofNullable(tool.getToolType()) == null) {
                log.warn("工具接入方式无法识别，已跳过：{} type={}", tool.getToolCode(), tool.getToolType());
                continue;
            }
            ToolRiskLevel riskLevel = ToolRiskLevel.ofNullable(tool.getRiskLevel());
            if (riskLevel == null) {
                riskLevel = ToolRiskLevel.LOW;
            }
            ToolExecutor delegate;
            try {
                delegate = toolExecutorFactory.create(tool);
            } catch (ServiceException e) {
                // 例如本地工具未登记 @LocalTool、配置缺失等：跳过该工具而不是让整个智能体无法装配
                log.warn("工具装配校验失败，已跳过 tool={} reason={}", tool.getToolCode(), e.getMessage());
                continue;
            }
            ToolExecutor guarded = new GuardedToolExecutor(tool, delegate, riskLevel, invocationMapper);
            ToolDefinition definition = ToolDefinitions.of(tool);
            result.put(ToolSpecBuilder.build(definition), guarded);
        }
        return result;
    }

    /**
     * 判断当前用户是否有权使用该工具
     * <p>
     * 优先使用随任务带入异步线程的用户上下文：Sa-Token 的登录态是 ThreadLocal 的，
     * 在线程池线程里直接调用只会抛异常并被当成无权限，导致工具被静默过滤。
     */
    private boolean permitted(AiTool tool) {
        if (StringUtils.isBlank(tool.getPermission())) {
            return true;
        }
        AiUserContext context = AiUserContext.get();
        if (context != null) {
            return context.hasPermission(tool.getPermission());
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
