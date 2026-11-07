package com.lucky.common.ai.model;

/**
 * 一次调用的业务上下文
 *
 * @param traceId 链路标识
 * @param scene   业务场景，用于路由与审计归类
 * @author lucky
 */
public record AiCallContext(String traceId, String scene) {

    public static AiCallContext of(String traceId, String scene) {
        return new AiCallContext(traceId, scene);
    }

}
