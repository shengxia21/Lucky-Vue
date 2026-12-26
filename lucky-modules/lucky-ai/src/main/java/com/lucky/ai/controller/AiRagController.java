package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.lucky.ai.domain.dto.RagRequest;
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
    public R<RagAnswer> ask(@Valid @RequestBody RagRequest request) {
        return R.ok(ragService.ask(request));
    }

    /**
     * 流式问答
     * <p>
     * 事件类型：references（引用分片）、message（增量内容）、done、error。
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody RagRequest request, HttpServletResponse response) {
        ServletUtils.prepareSseResponse(response);
        return ragService.stream(request);
    }

}
