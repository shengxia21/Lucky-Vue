package com.lucky.ai.api.domain;

/**
 * AI 助手流式回调
 * <p>
 * 业务模块通常没有 SSE 场景，因此契约用回调而不是 SseEmitter：
 * 调用方在自己的线程模型里决定如何落库、推送或忽略增量内容。
 *
 * @author lucky
 */
public interface AiAssistStreamListener {

    /**
     * 收到一段增量正文
     */
    void onToken(String token);

    /**
     * 正常结束
     */
    void onComplete();

    /**
     * 失败，失败原因由内核收敛后抛出
     */
    void onError(Throwable error);

}
