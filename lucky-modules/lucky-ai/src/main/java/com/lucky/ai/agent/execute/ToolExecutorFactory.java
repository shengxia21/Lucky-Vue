package com.lucky.ai.agent.execute;

import com.lucky.ai.tool.ToolDefinitions;
import com.lucky.ai.mcp.McpClientManager;
import com.lucky.ai.mcp.McpServerToolExecutor;
import com.lucky.ai.domain.AiTool;
import com.lucky.ai.enums.ToolType;
import com.lucky.common.agent.execute.HttpToolExecutor;
import com.lucky.common.agent.execute.HttpToolGuard;
import com.lucky.common.agent.execute.LocalToolExecutor;
import com.lucky.common.agent.tool.ToolDefinition;
import com.lucky.ai.config.ConditionalOnAiEnabled;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Service;

/**
 * 工具执行器工厂
 * <p>
 * 运行期装配（{@code ToolAssembler}）与审批后执行（{@code AiToolInvocationServiceImpl}）
 * 都需要按接入方式取执行器，逻辑集中在此，避免两处各写一个 switch 而漏掉新增类型。
 * <p>
 * HTTP 与本地执行器来自 {@code lucky-common-agent}，只依赖工具定义；
 * MCP 执行器仍在本模块，因为它要按服务ID取连接并遵守工具级配置。
 *
 * @author lucky
 */
@ConditionalOnAiEnabled
@Service
@RequiredArgsConstructor
public class ToolExecutorFactory {

    private final McpClientManager mcpClientManager;

    private final ApplicationContext applicationContext;

    private final HttpToolGuard httpToolGuard;

    /**
     * 按接入方式创建执行器
     *
     * @param tool 工具定义
     * @return 执行器，接入方式无法识别时返回 null
     */
    public ToolExecutor create(AiTool tool) {
        ToolType toolType = ToolType.ofNullable(tool.getToolType());
        if (toolType == null) {
            return null;
        }
        ToolDefinition definition = ToolDefinitions.of(tool);
        return switch (toolType) {
            case LOCAL -> new LocalToolExecutor(definition, applicationContext);
            case MCP -> new McpServerToolExecutor(definition, mcpClientManager);
            case HTTP -> new HttpToolExecutor(definition, httpToolGuard);
        };
    }

}
