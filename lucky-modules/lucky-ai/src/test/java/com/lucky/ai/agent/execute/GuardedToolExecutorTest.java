package com.lucky.ai.agent.execute;

import com.lucky.ai.context.ToolExecutionContext;
import com.lucky.common.ai.event.ToolEventTypes;
import com.lucky.ai.domain.AiToolInvocation;
import com.lucky.ai.enums.ToolRiskLevel;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import com.lucky.ai.context.AiUserContext;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.service.tool.ToolExecutor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 工具执行的取消拦截与申请人留痕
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
        AiUserContext.clear();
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

    @Test
    @DisplayName("落库时记录发起人：对话跑在线程池里，自动填充拿不到登录态，申请人要从用户上下文快照取")
    void recordsRequesterFromUserContext() {
        ToolExecutionContext.set(new ToolExecutionContext.Context("trace-1", 1L, "order-assistant", null));
        // 对话线程里没有 Sa-Token 登录态，只有请求线程带过来的用户上下文快照
        AiUserContext.set(new AiUserContext(9L, 3L, false, Set.of(), Set.of(1L)));
        when(delegate.execute(any(), any())).thenReturn("ok");
        ArgumentCaptor<AiToolInvocation> captor = ArgumentCaptor.forClass(AiToolInvocation.class);

        executor().execute(request(), null);

        verify(invocationMapper).insert(captor.capture());
        assertThat(captor.getValue().getCreateBy()).isEqualTo(9L);
        assertThat(captor.getValue().getCreateDept()).isEqualTo(3L);
    }

    @Test
    @DisplayName("没有用户上下文（如内部任务）时不预置申请人，交给自动填充按无用户处理")
    void leavesRequesterEmptyWithoutUserContext() {
        ToolExecutionContext.set(new ToolExecutionContext.Context("trace-1", 1L, "order-assistant", null));
        when(delegate.execute(any(), any())).thenReturn("ok");
        ArgumentCaptor<AiToolInvocation> captor = ArgumentCaptor.forClass(AiToolInvocation.class);

        executor().execute(request(), null);

        verify(invocationMapper).insert(captor.capture());
        assertThat(captor.getValue().getCreateBy()).isNull();
        assertThat(captor.getValue().getCreateDept()).isNull();
    }

    @Test
    @DisplayName("高风险工具审批单写入失败：不下发审批事件，也不把无效单号回给模型")
    void approvalInsertFailureDoesNotExposeFakeInvocationId() {
        when(invocationMapper.insert(any(AiToolInvocation.class))).thenThrow(new RuntimeException("db down"));
        GuardedToolExecutor executor = new GuardedToolExecutor("refund_order", "退款", delegate,
            ToolRiskLevel.HIGH, invocationMapper);
        List<ToolExecutionContext.ToolEvent> events = new ArrayList<>();
        ToolExecutionContext.set(new ToolExecutionContext.Context(
            "trace-1", 1L, "order-assistant", events::add));

        String result = executor.execute(request(), null);

        assertThat(result).contains("审批单创建失败").contains("未提交").doesNotContain("-1");
        assertThat(events).extracting(ToolExecutionContext.ToolEvent::type).containsExactly(ToolEventTypes.CALL);
        verify(delegate, never()).execute(any(), any());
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
