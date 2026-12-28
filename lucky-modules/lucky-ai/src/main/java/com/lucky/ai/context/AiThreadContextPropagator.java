package com.lucky.ai.context;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.lucky.common.ai.runtime.ChatExecution;
import com.lucky.common.ai.runtime.ChatExecutionHolder;
import com.lucky.common.ai.spi.AiCallContextPropagator;
import org.springframework.stereotype.Component;

/**
 * 业务线程上下文传播器
 * <p>
 * 模型回调与工具执行发生在框架线程上，而用户快照、工具事件上下文、评测标记、
 * 对话执行句柄都是 ThreadLocal。内核在发起流式调用时抓取快照、在回调前恢复，
 * 保证工具审批、权限过滤、知识库可见范围都能拿到正确身份，取消信号也能传到后续轮次。
 * <p>
 * 前三类上下文属于业务语义，因此实现放在业务模块，内核只依赖
 * {@link AiCallContextPropagator} 抽象；执行句柄是内核的取消信号，一并随快照带过线程边界。
 *
 * @author lucky
 */
@ConditionalOnAiEnabled
@Component
public class AiThreadContextPropagator implements AiCallContextPropagator {

    @Override
    public Object capture() {
        return new Snapshot(
            ToolExecutionContext.get(),
            AiUserContext.get(),
            EvalExecutionMarker.isActive(),
            ChatExecutionHolder.get()
        );
    }

    @Override
    public void apply(Object snapshot) {
        if (!(snapshot instanceof Snapshot state)) {
            return;
        }
        if (state.toolContext() == null) {
            ToolExecutionContext.clear();
        } else {
            ToolExecutionContext.set(state.toolContext());
        }
        if (state.userContext() == null) {
            AiUserContext.clear();
        } else {
            AiUserContext.set(state.userContext());
        }
        // 评测标记同样要跨线程带过去，否则回调线程里的工具执行器看不到标记，仍会生成审批单
        if (state.evalActive()) {
            EvalExecutionMarker.mark();
        } else {
            EvalExecutionMarker.clear();
        }
        // 执行句柄带过去，下一轮模型调用与后续回调才能看到取消信号
        ChatExecutionHolder.set(state.execution());
    }

    @Override
    public void clear() {
        ToolExecutionContext.clear();
        AiUserContext.clear();
        EvalExecutionMarker.clear();
        ChatExecutionHolder.clear();
    }

    /**
     * 上下文快照
     *
     * @param toolContext 工具事件上下文
     * @param userContext 用户上下文
     * @param evalActive  是否处于评测执行中
     * @param execution   对话执行句柄，未绑定时为空
     */
    private record Snapshot(ToolExecutionContext.Context toolContext, AiUserContext userContext,
                            boolean evalActive, ChatExecution execution) {

    }

}
