package com.lucky.ai.agent;

import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/**
 * 动态智能体接口
 * <p>
 * 平台不预置多个接口，而是用同一个接口承载所有智能体：
 * 系统提示词运行时传入，模型、工具、知识库由装配阶段决定。
 *
 * @author lucky
 */
public interface AgentAssistant {

    /**
     * 单轮对话
     *
     * @param system  系统提示词
     * @param message 用户输入
     * @return 模型回复
     */
    @SystemMessage("{{system}}")
    String chat(@V("system") String system, @UserMessage String message);

}
