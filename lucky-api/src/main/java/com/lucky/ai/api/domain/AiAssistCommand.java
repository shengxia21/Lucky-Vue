package com.lucky.ai.api.domain;

/**
 * AI 助手调用请求
 * <p>
 * 面向业务模块的稳定契约：只描述「用哪个场景、问什么、以谁的身份问」，
 * 不暴露模型、路由、密钥等平台内部配置。
 *
 * @param scene        场景标识，为空时按通用对话处理，取值见 {@link com.lucky.ai.api.AiScenes}
 * @param message      用户消息
 * @param systemPrompt 系统提示词，可为空
 * @param userId       发起用户，用于配额与审计，可为空（后台任务）
 * @param deptId       发起部门，用于配额与审计，可为空
 * @param traceId      链路标识，为空时由实现生成
 * @author lucky
 */
public record AiAssistCommand(
    String scene,
    String message,
    String systemPrompt,
    Long userId,
    Long deptId,
    String traceId
) {

    /**
     * 构建一次最小调用请求
     *
     * @param scene   场景标识
     * @param message 用户消息
     * @param userId  发起用户
     * @param deptId  发起部门
     */
    public static AiAssistCommand of(String scene, String message, Long userId, Long deptId) {
        return new AiAssistCommand(scene, message, null, userId, deptId, null);
    }

}
