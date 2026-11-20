package com.lucky.common.ai.model;

/**
 * 同步对话结果
 * <p>
 * 相比直接返回字符串，这里额外带上 Token 用量、耗时与结束原因，
 * 便于上层在「响应正文为空」时给出可解释的提示。
 *
 * @param text             模型回复正文，可能为空字符串
 * @param promptTokens     输入 Token，未知时为 0
 * @param completionTokens 输出 Token，未知时为 0
 * @param latencyMs        调用耗时（毫秒）
 * @param finishReason     结束原因，未知时为 null
 * @author lucky
 */
public record ChatResult(
    String text,
    int promptTokens,
    int completionTokens,
    long latencyMs,
    String finishReason
) {

}
