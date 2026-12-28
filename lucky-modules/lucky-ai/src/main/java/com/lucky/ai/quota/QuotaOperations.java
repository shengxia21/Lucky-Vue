package com.lucky.ai.quota;

import com.lucky.ai.domain.model.QuotaUsage;

/**
 * 配额运行时契约
 * <p>
 * 供网关上的配额守卫与计量采集器依赖，避免能力域包反向依赖 service 分层包；
 * 具体实现由 {@code AiQuotaServiceImpl} 提供。
 *
 * @author lucky
 */
public interface QuotaOperations {

    /**
     * 调用前校验：任一命中的配额超限即抛异常
     * <p>
     * 全局配额始终参与校验；{@code userId} / {@code deptId} 为空时只校验全局层，
     * 保证没有用户归属的后台调用也受总额度约束。
     *
     * @param userId 用户ID，可为空
     * @param deptId 部门ID，可为空
     */
    void assertAvailable(Long userId, Long deptId);

    /**
     * 调用前校验并原子预扣估算用量
     * <p>
     * 带 {@code traceId} 时会在实时存储中原子完成「检查是否超限 + 预扣估算用量」，
     * 调用结束后由 {@link #release(String)} 释放，或在 {@link #accumulate(QuotaUsage)} 中按实际用量结算；
     * {@code traceId} 为空时退化为只读校验。
     *
     * @param userId  用户ID，可为空
     * @param deptId  部门ID，可为空
     * @param traceId 链路标识，可为空
     */
    void assertAvailable(Long userId, Long deptId, String traceId);

    /**
     * 释放该链路尚未结算的配额预扣
     *
     * @param traceId 链路标识
     */
    void release(String traceId);

    /**
     * 调用后累加用量
     * <p>
     * 只处理成功调用，失败调用不计费由调用方过滤。带链路标识时会把调用前的预扣
     * 按「实际用量 - 预扣量」结算差额。
     *
     * @param usage 配额计量信息，含用户、部门、模型、Token 数与链路标识
     */
    void accumulate(QuotaUsage usage);

}
