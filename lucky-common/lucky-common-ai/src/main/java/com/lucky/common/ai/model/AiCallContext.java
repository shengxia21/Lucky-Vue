package com.lucky.common.ai.model;

/**
 * 一次调用的业务上下文
 * <p>
 * 用户与部门在请求线程内解析后带入，避免流式回调线程读取登录态失败。
 *
 * @param traceId 链路标识
 * @param scene   业务场景，用于路由与审计归类
 * @param userId  发起用户，可为空
 * @param deptId  发起部门，可为空
 * @author lucky
 */
public record AiCallContext(String traceId, String scene, Long userId, Long deptId) {

    public static AiCallContext of(String traceId, String scene) {
        return new AiCallContext(traceId, scene, null, null);
    }

    public static AiCallContext of(String traceId, String scene, Long userId, Long deptId) {
        return new AiCallContext(traceId, scene, userId, deptId);
    }

}
