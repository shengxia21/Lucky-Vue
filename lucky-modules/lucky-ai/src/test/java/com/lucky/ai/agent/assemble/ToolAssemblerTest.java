package com.lucky.ai.agent.assemble;

import com.lucky.ai.agent.execute.ToolExecutorFactory;
import com.lucky.ai.domain.AiTool;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import com.lucky.ai.mapper.AiToolMapper;
import com.lucky.common.core.exception.ServiceException;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.service.tool.ToolExecutor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * 工具装配的失败隔离
 * <p>
 * 单个工具校验不通过（如本地工具未登记 @LocalTool、HTTP 地址配置非法）时只跳过该工具并记录日志，
 * 不能把未通过安全校验的工具暴露给模型，也不能让整个智能体无法装配。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class ToolAssemblerTest {

    @Mock
    private AiToolMapper toolMapper;
    @Mock
    private AiToolInvocationMapper invocationMapper;
    @Mock
    private ToolExecutorFactory toolExecutorFactory;

    @InjectMocks
    private ToolAssembler toolAssembler;

    @Test
    @DisplayName("工具执行器创建因安全校验失败时跳过该工具，结果中不暴露")
    void skipsToolWhenExecutorCreationRejected() {
        AiTool tool = tool(1L, "refund_order", "local");
        when(toolMapper.selectEnabledByIds(List.of(1L))).thenReturn(List.of(tool));
        when(toolExecutorFactory.create(tool)).thenThrow(new ServiceException("本地工具 Bean 未登记（缺少 @LocalTool）"));

        Map<ToolSpecification, ToolExecutor> assembled = toolAssembler.assemble(List.of(1L));

        assertThat(assembled).isEmpty();
    }

    @Test
    @DisplayName("正常工具照常装配，不受其他工具校验失败影响")
    void keepsValidToolsWhenAnotherFails() {
        AiTool invalid = tool(1L, "bad_tool", "local");
        AiTool valid = tool(2L, "query_order", "http");
        when(toolMapper.selectEnabledByIds(List.of(1L, 2L))).thenReturn(List.of(invalid, valid));
        when(toolExecutorFactory.create(invalid)).thenThrow(new ServiceException("本地工具 Bean 未登记（缺少 @LocalTool）"));
        when(toolExecutorFactory.create(valid)).thenReturn((request, memoryId) -> "ok");

        Map<ToolSpecification, ToolExecutor> assembled = toolAssembler.assemble(List.of(1L, 2L));

        assertThat(assembled).hasSize(1);
        assertThat(assembled.keySet()).extracting(ToolSpecification::name).containsExactly("query_order");
    }

    private static AiTool tool(Long id, String code, String type) {
        AiTool tool = new AiTool();
        tool.setToolId(id);
        tool.setToolCode(code);
        tool.setToolName(code);
        tool.setToolType(type);
        tool.setDescription("测试工具");
        tool.setParamsSchema("[]");
        tool.setRiskLevel("low");
        tool.setConfig("{}");
        return tool;
    }

}
