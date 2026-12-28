package com.lucky.ai.quota;

import com.lucky.ai.domain.AiQuota;

/**
 * 配额实时用量与预扣存储
 * <p>
 * 解决「校验通过后、累加之前」的并发窗口：调用前在存储层原子地完成
 * 「判断是否超限 + 预扣一笔估算用量」，调用成功后按实际用量结算差额，
 * 调用失败或取消时释放预扣，避免多个请求同时穿过额度上限。
 * <p>
 * 实现需要保证 {@link #reserve} 与 {@link #settle} / {@link #release} 对同一配额的原子性，
 * Redis 实现通过 Lua 脚本单线程执行保证。
 *
 * @author lucky
 */
public interface QuotaUsageStore {

    /**
     * 原子检查并预扣配额
     *
     * @param traceId          链路标识，用于关联同一调用的预扣与结算
     * @param quota            配额快照（含上限、周期与数据库中的已用基准）
     * @param reserveTokens    本次预扣的 Token 估算值
     * @param reserveCostMicros 本次预扣的费用估算值（微元）
     * @param ttlSeconds       实时计数有效期（到周期重置时间为止）
     * @return 预扣结果，不允许时标明 Token 还是费用超限
     */
    ReserveResult reserve(String traceId, AiQuota quota, long reserveTokens, long reserveCostMicros, long ttlSeconds);

    /**
     * 调用成功后结算：把预扣差额调整为实际用量，并移除预扣记录
     *
     * @param traceId          链路标识
     * @param quota            配额快照
     * @param actualTokens     实际消耗 Token
     * @param actualCostMicros 实际消耗费用（微元）
     * @param ttlSeconds       实时计数有效期
     */
    void settle(String traceId, AiQuota quota, long actualTokens, long actualCostMicros, long ttlSeconds);

    /**
     * 释放该链路尚未结算的预扣（调用失败、取消或校验异常）
     *
     * @param traceId 链路标识
     */
    void release(String traceId);

    /**
     * 清除某个配额的实时计数（配额修改、重置或删除时调用）
     *
     * @param quotaId 配额ID
     */
    void evict(Long quotaId);

    /**
     * 预扣结果
     *
     * @param permitted           是否允许调用
     * @param tokenQuotaExhausted 不允许时是否因 Token 超限（否则为费用超限）
     * @param reservedTokens      本次实际预扣的 Token 数（用于对账与排查）
     * @param reservedCostMicros  本次实际预扣的费用（微元，用于对账与排查）
     */
    record ReserveResult(boolean permitted, boolean tokenQuotaExhausted, long reservedTokens, long reservedCostMicros) {

        public static ReserveResult allowed() {
            return new ReserveResult(true, false, 0L, 0L);
        }

        public static ReserveResult allowed(long reservedTokens, long reservedCostMicros) {
            return new ReserveResult(true, false, reservedTokens, reservedCostMicros);
        }

        public static ReserveResult tokenExhausted() {
            return new ReserveResult(false, true, 0L, 0L);
        }

        public static ReserveResult costExhausted() {
            return new ReserveResult(false, false, 0L, 0L);
        }

    }

}
