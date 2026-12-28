package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.lucky.ai.domain.bo.RagAskBo;
import com.lucky.ai.domain.vo.RagAnswer;
import com.lucky.ai.rag.RagService;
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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * RAG 知识库问答
 * <p>
 * 仅校验登录，不要求管理权限：问答面向所有已登录业务用户开放，
 * 可检索的知识库范围由可见范围与资源授权在检索链路内统一过滤。
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/rag")
public class AiRagController {

    private final RagService ragService;

    /**
     * 同步问答，返回答案与引用
     */
    @PostMapping("/ask")
    public R<RagAnswer> ask(@Valid @RequestBody RagAskBo request) {
        return R.ok(ragService.ask(request));
    }

    /**
     * 流式问答
     * <p>
     * 事件类型：references（引用分片）、message（增量内容）、done、error。
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody RagAskBo request, HttpServletResponse response) {
        ServletUtils.prepareSseResponse(response);
        return ragService.stream(request);
    }

}
