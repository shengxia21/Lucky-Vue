package com.lucky.common.ai.spi;

import com.lucky.common.ai.model.AiCallContext;

/**
 * 调用前置校验
 * <p>
 * 网关在真正发起模型调用之前回调，用于配额、限流、黑白名单等拦截。
 * 校验不通过直接抛异常即可，网关不会发起调用。
 * <p>
 * 放在调用前而不是调用后，是为了避免「先花钱再拒绝」——超限的请求不该产生 Token 消耗。
 * <p>
 * 覆盖范围：{@code AiGateway.chat / stream / embedding}，以及 AiServices 链路
 * （框架自行驱动模型，由 {@code MeteredStreamingChatModel} 在每轮调用前显式触发）。
 * 新增链路时务必确认校验点，否则拦截会在这里出现静默缺口。
 *
 * @author lucky
 */
@FunctionalInterface
public interface AiCallGuard {

    /**
     * 调用前校验
     *
     * @param context 调用上下文
     */
    void beforeCall(AiCallContext context);

    /**
     * 调用结束回执
     * <p>
     * 与 {@link #beforeCall(AiCallContext)} 成对调用：无论调用成功、失败、被取消，
     * 网关或模型包装层都会在本次调用结束时回调一次，供配额预扣释放、并发计数等收尾。
     * 默认实现为空，不关心收尾的守卫无需覆写。
     *
     * @param context 调用上下文
     * @param success 本次调用是否成功产出结果
     */
    default void afterCall(AiCallContext context, boolean success) {
    }

}
