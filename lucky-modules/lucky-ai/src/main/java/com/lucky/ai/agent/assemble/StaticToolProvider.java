package com.lucky.ai.agent.assemble;

import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderRequest;
import dev.langchain4j.service.tool.ToolProviderResult;

import java.util.Map;

/**
 * 静态工具提供者
 * <p>
 * 工具集合在装配阶段已经确定（本地工具 + MCP 工具合并），
 * 这里只负责把现成的集合交给 LangChain4j，不做运行时动态解析。
 *
 * @author lucky
 */
public class StaticToolProvider implements ToolProvider {

    private final Map<ToolSpecification, ToolExecutor> tools;

    public StaticToolProvider(Map<ToolSpecification, ToolExecutor> tools) {
        this.tools = tools;
    }

    @Override
    public ToolProviderResult provideTools(ToolProviderRequest request) {
        return ToolProviderResult.builder()
            .addAll(tools)
            .build();
    }

}
