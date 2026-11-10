package com.lucky.common.ai.model;

/**
 * 一次模型调用的用量与结果
 *
 * @param traceId          链路标识，用于串联业务请求与审计日志
 * @param scene            业务场景
 * @param userId           发起用户，异步线程读不到登录态时由调用方预先带入
 * @param deptId           发起部门
 * @param providerId       厂商标识
 * @param modelId          模型主键
 * @param modelKey         模型标识
 * @param providerCode     厂商编码
 * @param promptTokens     输入 Token
 * @param completionTokens 输出 Token
 * @param latencyMs        耗时（毫秒）
 * @param success          是否成功
 * @param errorMsg         失败原因
 * @author lucky
 */
public record AiUsage(
    String traceId,
    String scene,
    Long userId,
    Long deptId,
    Long providerId,
    Long modelId,
    String modelKey,
    String providerCode,
    int promptTokens,
    int completionTokens,
    long latencyMs,
    boolean success,
    String errorMsg
) {

    public int totalTokens() {
        return promptTokens + completionTokens;
    }

}
