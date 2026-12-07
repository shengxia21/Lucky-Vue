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

    /**
     * 默认场景
     * <p>
     * 仅在内核需要兜底构造上下文时使用：正常情况下业务侧会显式指定场景，
     * 这里的取值与平台的通用对话场景保持一致。
     */
    public static final String DEFAULT_SCENE = "chat";

    public static AiCallContext of(String traceId, String scene) {
        return new AiCallContext(traceId, scene, null, null);
    }

    public static AiCallContext of(String traceId, String scene, Long userId, Long deptId) {
        return new AiCallContext(traceId, scene, userId, deptId);
    }

}
