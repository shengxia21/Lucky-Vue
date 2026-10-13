package com.lucky.ai.capability.chat;

import com.lucky.ai.capability.chat.chain.ChatStreamExecutor;
import com.lucky.common.mybatis.core.controller.BaseController;
import jakarta.annotation.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/**
 * 聊天控制器
 *
 * @author lucky
 */
@RestController
@RequestMapping("/ai/chat")
public class ChatController extends BaseController {

    @Resource
    private ChatStreamExecutor chatStreamExecutor;

    /**
     * 发送消息（流式 SSE）
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> chatStream(@RequestBody ChatRequest query) {
        return chatStreamExecutor.chatStream(query);
    }

}
