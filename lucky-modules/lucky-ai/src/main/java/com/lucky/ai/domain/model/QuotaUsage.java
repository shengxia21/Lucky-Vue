package com.lucky.ai.domain.model;

import com.lucky.common.ai.model.AiUsage;

/**
 * 配额计量信息
 * <p>
 * 只保留分层匹配与计价用到的字段，避免配额服务依赖网关的完整用量对象。
 *
 * @param userId           发起用户ID
 * @param deptId           发起部门ID
 * @param modelId          模型ID，用于取千 Token 单价
 * @param promptTokens     输入 Token
 * @param completionTokens 输出 Token
 * @param traceId          链路标识，用于结算调用前的配额预扣
 * @author lucky
 */
public record QuotaUsage(
    Long userId,
    Long deptId,
    Long modelId,
    int promptTokens,
    int completionTokens,
    String traceId
) {

    public QuotaUsage(Long userId, Long deptId, Long modelId, int promptTokens, int completionTokens) {
        this(userId, deptId, modelId, promptTokens, completionTokens, null);
    }

    /**
     * 由网关用量记录转换为配额计量信息
     *
     * @param usage 网关用量记录
     * @return 配额计量信息
     */
    public static QuotaUsage of(AiUsage usage) {
        return new QuotaUsage(usage.userId(), usage.deptId(), usage.modelId(),
            usage.promptTokens(), usage.completionTokens(), usage.traceId());
    }

    /**
     * 本次调用消耗的总 Token
     *
     * @return 输入与输出 Token 之和
     */
    public long totalTokens() {
        return (long) promptTokens + completionTokens;
    }

}
