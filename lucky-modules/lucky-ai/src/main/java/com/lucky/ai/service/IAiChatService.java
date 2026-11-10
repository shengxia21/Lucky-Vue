package com.lucky.ai.service;

import com.lucky.ai.domain.dto.AiChatRequest;
import com.lucky.ai.domain.vo.AiModelTestVo;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * AI 对话服务
 *
 * @author lucky
 */
public interface IAiChatService {

    /**
     * 流式对话
     *
     * @param request 对话请求
     * @return SSE 连接
     */
    SseEmitter stream(AiChatRequest request);

    /**
     * 同步对话，用于模型连通性测试
     *
     * @param modelId     模型ID
     * @param userMessage 用户消息
     * @return 测试结果，含正文、Token 用量与耗时
     */
    AiModelTestVo test(Long modelId, String userMessage);

}
