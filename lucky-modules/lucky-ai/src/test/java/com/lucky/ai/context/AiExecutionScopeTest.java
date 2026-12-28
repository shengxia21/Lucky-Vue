package com.lucky.ai.context;

import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiCallContextHolder;
import com.lucky.common.ai.runtime.ChatExecution;
import com.lucky.common.ai.runtime.ChatExecutionHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 执行上下文作用域
 * <p>
 * 作用域的核心承诺是「进入覆盖、退出恢复」：线程池会复用线程，
 * 任何一项上下文漏清都会让下一个请求带着上一个请求的身份、工具通道或取消句柄运行。
 *
 * @author lucky
 */
class AiExecutionScopeTest {

    @AfterEach
    void clearThreadLocals() {
        AiCallContextHolder.clear();
        ToolExecutionContext.clear();
        ChatExecutionHolder.clear();
        EvalExecutionMarker.clear();
    }

    @Test
    @DisplayName("作用域退出后清理绑定，线程池复用不会串号")
    void clearsBindingsOnClose() {
        AiCallContext context = AiCallContext.of("trace-1", "chat", 1L, 2L);
        ToolExecutionContext.Context tool = new ToolExecutionContext.Context("trace-1", 3L, "agent", null);
        ChatExecution execution = new ChatExecution();

        try (AiExecutionScope ignored = AiExecutionScope.open(context, tool, execution)) {
            assertThat(AiCallContextHolder.get()).isSameAs(context);
            assertThat(ToolExecutionContext.get()).isSameAs(tool);
            assertThat(ChatExecutionHolder.get()).isSameAs(execution);
            assertThat(EvalExecutionMarker.isActive()).isFalse();
        }

        assertThat(AiCallContextHolder.get()).isNull();
        assertThat(ToolExecutionContext.get()).isNull();
        assertThat(ChatExecutionHolder.get()).isNull();
        assertThat(EvalExecutionMarker.isActive()).isFalse();
    }

    @Test
    @DisplayName("嵌套作用域退出时恢复外层的上下文与评测标记")
    void restoresPreviousBindingsForNestedScopes() {
        AiCallContext outerContext = AiCallContext.of("trace-outer", "chat", 1L, 2L);
        AiCallContext innerContext = AiCallContext.of("trace-inner", "eval:rag", 5L, 6L);

        try (AiExecutionScope outer = AiExecutionScope.open(outerContext)) {
            assertThat(EvalExecutionMarker.isActive()).isFalse();
            try (AiExecutionScope inner = AiExecutionScope.open(innerContext,
                new ToolExecutionContext.Context("trace-inner", 9L, "agent", null), new ChatExecution())) {
                assertThat(AiCallContextHolder.get()).isSameAs(innerContext);
            }
            assertThat(AiCallContextHolder.get()).isSameAs(outerContext);
            assertThat(ToolExecutionContext.get()).isNull();
            assertThat(ChatExecutionHolder.get()).isNull();
        }

        try (AiExecutionScope eval = AiExecutionScope.openEval()) {
            assertThat(EvalExecutionMarker.isActive()).isTrue();
            try (AiExecutionScope nested = AiExecutionScope.open(outerContext)) {
                assertThat(EvalExecutionMarker.isActive()).isTrue();
            }
            assertThat(EvalExecutionMarker.isActive()).isTrue();
        }
        assertThat(EvalExecutionMarker.isActive()).isFalse();
    }

}
