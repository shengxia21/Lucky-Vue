package com.lucky.ai.agent;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.TokenStream;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/**
 * 动态智能体接口
 * <p>
 * 平台不预置多个接口，而是用同一个接口承载所有智能体：
 * 系统提示词运行时传入，模型、工具、知识库由装配阶段决定。
 * <p>
 * 只提供流式方法：智能体回答通常较长，同步返回会让首字延迟等于总耗时；
 * 工具调用过程也需要流式回调才能实时推送。
 *
 * @author lucky
 */
public interface AgentAssistant {

    /**
     * 流式单轮对话
     *
     * @param system  系统提示词
     * @param message 用户输入
     * @return 流式响应，调用 {@code start()} 后才真正发起请求
     */
    @SystemMessage("{{system}}")
    TokenStream stream(@V("system") String system, @UserMessage String message);

}
