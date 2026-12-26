package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.dto.AiChatRequest;
import com.lucky.ai.domain.vo.AiModelTestVo;
import com.lucky.ai.service.IAiChatService;
import com.lucky.common.core.domain.R;
import com.lucky.common.core.utils.ServletUtils;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * AI 对话接口
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/chat")
public class AiChatController {

    private final IAiChatService chatService;

    /**
     * 流式对话
     * <p>
     * 事件类型：message（增量内容）、done（结束）、error（失败）。
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody AiChatRequest request, HttpServletResponse response) {
        ServletUtils.prepareSseResponse(response);
        return chatService.stream(request);
    }

    /**
     * 模型连通性测试
     */
    @SaCheckPermission("ai:model:test")
    @PostMapping("/test")
    public R<AiModelTestVo> test(@RequestParam Long modelId, @RequestParam String message) {
        return R.ok(chatService.test(modelId, message));
    }

}
