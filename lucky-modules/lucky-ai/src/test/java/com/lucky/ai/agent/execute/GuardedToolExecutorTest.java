package com.lucky.ai.agent.execute;

import com.lucky.ai.agent.support.ToolExecutionContext;
import com.lucky.ai.enums.ToolRiskLevel;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.service.tool.ToolExecutor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 工具执行的取消拦截
 * <p>
 * 用户关掉页面后，最不能接受的是「服务端还在继续调业务接口」——尤其是写操作：
 * 没人看得到结果，数据却已经改了。这里锁住这道闸门。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class GuardedToolExecutorTest {

    @Mock
    private ToolExecutor delegate;
    @Mock
    private AiToolInvocationMapper invocationMapper;

    @AfterEach
    void clearContext() {
        ToolExecutionContext.clear();
    }

    @Test
    @DisplayName("对话已取消：工具直接跳过，不触达外部系统")
    void skipsWhenCancelled() {
        ToolExecutionContext.set(new ToolExecutionContext.Context(
            "trace-1", 1L, "order-assistant", null, () -> true));
        GuardedToolExecutor executor = executor();

        String result = executor.execute(request(), null);

        assertThat(result).contains("已取消");
        verify(delegate, never()).execute(any(), any());
        verify(invocationMapper, never()).insert(any(com.lucky.ai.domain.AiToolInvocation.class));
    }

    @Test
    @DisplayName("未取消时正常执行并落审计")
    void executesWhenNotCancelled() {
        ToolExecutionContext.set(new ToolExecutionContext.Context(
            "trace-1", 1L, "order-assistant", null, () -> false));
        GuardedToolExecutor executor = executor();
        org.mockito.Mockito.when(delegate.execute(any(), any())).thenReturn("{\"status\":\"已发货\"}");

        String result = executor.execute(request(), null);

        assertThat(result).contains("已发货");
        verify(delegate).execute(any(), any());
        verify(invocationMapper).insert(any(com.lucky.ai.domain.AiToolInvocation.class));
    }

    @Test
    @DisplayName("没有取消信号源（如评测）时按未取消处理")
    void executesWithoutSignalSource() {
        ToolExecutionContext.set(new ToolExecutionContext.Context("trace-1", 1L, "order-assistant", null));
        GuardedToolExecutor executor = executor();
        org.mockito.Mockito.when(delegate.execute(any(), any())).thenReturn("ok");

        assertThat(executor.execute(request(), null)).isEqualTo("ok");
    }

    private GuardedToolExecutor executor() {
        return new GuardedToolExecutor("query_order", "查询订单", delegate, ToolRiskLevel.LOW, invocationMapper);
    }

    private ToolExecutionRequest request() {
        return ToolExecutionRequest.builder()
            .id("call-1")
            .name("query_order")
            .arguments("{\"orderNo\":\"A1001\"}")
            .build();
    }

}
