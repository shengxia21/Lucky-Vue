package com.lucky.ai.service;

import com.lucky.ai.domain.dto.AgentChatRequest;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 智能体对话服务
 *
 * @author lucky
 */
public interface IAgentChatService {

    /**
     * 执行一次智能体对话
     * <p>
     * 返回 SSE 连接，事件包括：start、tool（工具调用过程）、message、done、error。
     *
     * @param request 对话请求
     */
    SseEmitter chat(AgentChatRequest request);

}
