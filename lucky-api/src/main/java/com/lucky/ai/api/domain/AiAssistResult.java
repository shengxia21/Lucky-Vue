package com.lucky.ai.api.domain;

/**
 * AI 助手同步调用结果
 *
 * @param traceId          链路标识，可用于在调用日志中追溯本次消耗
 * @param text             模型回复正文，可能为空字符串
 * @param promptTokens     输入 Token，未知时为 0
 * @param completionTokens 输出 Token，未知时为 0
 * @param latencyMs        调用耗时（毫秒）
 * @param finishReason     结束原因，未知时为 null
 * @author lucky
 */
public record AiAssistResult(
    String traceId,
    String text,
    int promptTokens,
    int completionTokens,
    long latencyMs,
    String finishReason
) {

}
