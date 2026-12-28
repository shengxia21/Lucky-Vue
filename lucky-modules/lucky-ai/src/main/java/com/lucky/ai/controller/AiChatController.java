package com.lucky.ai.controller;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import com.lucky.common.web.core.BaseController;
import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiChatBo;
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
 * <p>
 * 仅校验登录，不要求管理权限：对话面向所有已登录业务用户开放，
 * 模型可用范围由资源授权在调用链内校验；智能体对话另按智能体权限控制。
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/chat")
public class AiChatController extends BaseController {

    private final IAiChatService chatService;

    /**
     * 流式对话
     * <p>
     * 事件类型：message（增量内容）、done（结束）、error（失败）。
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody AiChatBo request, HttpServletResponse response) {
        ServletUtils.prepareSseResponse(response);
        return chatService.stream(request);
    }

    /**
     * 模型连通性测试
     * <p>
     * 该接口自行探测模型，因此要求模型测试权限，并复用对话入口的模型可用性校验。
     */
    @SaCheckPermission("ai:model:test")
    @PostMapping("/test")
    public R<AiModelTestVo> test(@NotNull(message = "模型ID不能为空") @RequestParam Long modelId,
                                 @NotBlank(message = "测试消息不能为空") @RequestParam String message) {
        return R.ok(chatService.test(modelId, message));
    }

}
