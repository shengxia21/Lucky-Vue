package com.lucky.ai.quota;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.lucky.ai.domain.AiQuota;
import com.lucky.common.core.exception.ServiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 配额实时用量与预扣的 Redis 实现
 * <p>
 * 每个配额一个 Hash 存实时用量（tokens 为 Token 数，cost 为微元整数，避免浮点误差），
 * 每条链路一个 Hash 存预扣明细；检查、预扣、结算、释放全部通过 Lua 脚本原子执行，
 * 多实例部署下也能保证并发请求不会同时穿过额度上限。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Component
@RequiredArgsConstructor
public class RedisQuotaUsageStore implements QuotaUsageStore {

    private static final String RT_PREFIX = "ai:quota:rt:";

    private static final String RESV_PREFIX = "ai:quota:resv:";

    /**
     * 费用换算为微元的比例（与 ai_quota.used_cost 小数位一致）
     */
    private static final BigDecimal MICROS = BigDecimal.valueOf(1_000_000L);

    /**
     * 预扣记录过期时间：远大于单次流式调用超时，兜底清理异常中断遗留的预扣
     */
    private static final long RESERVATION_TTL_SECONDS = 30 * 60L;

    /**
     * 预扣脚本：返回 code;reservedTokens;reservedCost
     * code: 0 允许，1 Token 超限，2 费用超限
     */
    private static final String RESERVE_SCRIPT = """
        local rtKey = KEYS[1]
        local resvKey = KEYS[2]
        local quotaId = ARGV[1]
        local tokenLimit = tonumber(ARGV[2])
        local costLimit = tonumber(ARGV[3])
        local reserveTokens = tonumber(ARGV[4])
        local reserveCost = tonumber(ARGV[5])
        local initTokens = tonumber(ARGV[6])
        local initCost = tonumber(ARGV[7])
        local ttl = tonumber(ARGV[8])
        local resvTtl = tonumber(ARGV[9])
        if redis.call('EXISTS', rtKey) == 0 then
            redis.call('HSET', rtKey, 'tokens', initTokens, 'cost', initCost)
            redis.call('EXPIRE', rtKey, ttl)
        end
        local usedTokens = tonumber(redis.call('HGET', rtKey, 'tokens')) or 0
        local usedCost = tonumber(redis.call('HGET', rtKey, 'cost')) or 0
        if tokenLimit > 0 and usedTokens >= tokenLimit then
            return '1;0;0'
        end
        if costLimit > 0 and usedCost >= costLimit then
            return '2;0;0'
        end
        local resTokens = 0
        if tokenLimit > 0 and reserveTokens > 0 then
            local remaining = tokenLimit - usedTokens
            resTokens = math.min(reserveTokens, remaining)
            if resTokens > 0 then
                redis.call('HINCRBY', rtKey, 'tokens', resTokens)
            end
        end
        local resCost = 0
        if costLimit > 0 and reserveCost > 0 then
            local remainingCost = costLimit - usedCost
            resCost = math.min(reserveCost, remainingCost)
            if resCost > 0 then
                redis.call('HINCRBY', rtKey, 'cost', resCost)
            end
        end
        if resTokens > 0 or resCost > 0 then
            if resTokens > 0 then
                redis.call('HINCRBY', resvKey, 'tokens:' .. quotaId, resTokens)
            end
            if resCost > 0 then
                redis.call('HINCRBY', resvKey, 'cost:' .. quotaId, resCost)
            end
            redis.call('EXPIRE', resvKey, resvTtl)
        end
        return '0;' .. tostring(resTokens) .. ';' .. tostring(resCost)
        """;

    /**
     * 结算脚本：按「实际 - 预扣」调整实时用量，并移除预扣明细
     */
    private static final String SETTLE_SCRIPT = """
        local rtKey = KEYS[1]
        local resvKey = KEYS[2]
        local quotaId = ARGV[1]
        local actualTokens = tonumber(ARGV[2])
        local actualCost = tonumber(ARGV[3])
        local initTokens = tonumber(ARGV[4])
        local initCost = tonumber(ARGV[5])
        local ttl = tonumber(ARGV[6])
        local tokenField = 'tokens:' .. quotaId
        local costField = 'cost:' .. quotaId
        local reservedTokens = tonumber(redis.call('HGET', resvKey, tokenField)) or 0
        local reservedCost = tonumber(redis.call('HGET', resvKey, costField)) or 0
        if redis.call('EXISTS', rtKey) == 0 then
            redis.call('HSET', rtKey, 'tokens', initTokens, 'cost', initCost)
            redis.call('EXPIRE', rtKey, ttl)
        end
        local deltaTokens = actualTokens - reservedTokens
        if deltaTokens ~= 0 then
            local nextTokens = (tonumber(redis.call('HGET', rtKey, 'tokens')) or 0) + deltaTokens
            if nextTokens < 0 then nextTokens = 0 end
            redis.call('HSET', rtKey, 'tokens', nextTokens)
        end
        local deltaCost = actualCost - reservedCost
        if deltaCost ~= 0 then
            local nextCost = (tonumber(redis.call('HGET', rtKey, 'cost')) or 0) + deltaCost
            if nextCost < 0 then nextCost = 0 end
            redis.call('HSET', rtKey, 'cost', nextCost)
        end
        if reservedTokens ~= 0 then
            redis.call('HDEL', resvKey, tokenField)
        end
        if reservedCost ~= 0 then
            redis.call('HDEL', resvKey, costField)
        end
        if redis.call('HLEN', resvKey) == 0 then
            redis.call('DEL', resvKey)
        end
        return 1
        """;

    /**
     * 释放脚本：把该链路剩余预扣从实时用量中扣回，并删除预扣记录
     */
    private static final String RELEASE_SCRIPT = """
        local resvKey = KEYS[1]
        local rtPrefix = ARGV[1]
        local entries = redis.call('HGETALL', resvKey)
        if #entries == 0 then
            return 0
        end
        for i = 1, #entries, 2 do
            local field = entries[i]
            local value = tonumber(entries[i + 1]) or 0
            local sep = string.find(field, ':')
            if sep and value ~= 0 then
                local name = string.sub(field, 1, sep - 1)
                local quotaId = string.sub(field, sep + 1)
                local rtKey = rtPrefix .. quotaId
                if redis.call('EXISTS', rtKey) == 1 then
                    local current = tonumber(redis.call('HGET', rtKey, name)) or 0
                    local next = current - value
                    if next < 0 then next = 0 end
                    redis.call('HSET', rtKey, name, next)
                end
            end
        end
        redis.call('DEL', resvKey)
        return 1
        """;

    private static final DefaultRedisScript<String> RESERVE = new DefaultRedisScript<>(RESERVE_SCRIPT, String.class);

    private static final DefaultRedisScript<Long> SETTLE = new DefaultRedisScript<>(SETTLE_SCRIPT, Long.class);

    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>(RELEASE_SCRIPT, Long.class);

    private final StringRedisTemplate redisTemplate;

    @Override
    public ReserveResult reserve(String traceId, AiQuota quota, long reserveTokens, long reserveCostMicros,
                                 long ttlSeconds) {
        String rtKey = RT_PREFIX + quota.getQuotaId();
        String resvKey = RESV_PREFIX + traceId;
        String result = redisTemplate.execute(RESERVE, List.of(rtKey, resvKey),
            String.valueOf(quota.getQuotaId()),
            String.valueOf(tokenLimitOf(quota)),
            String.valueOf(costLimitMicrosOf(quota)),
            String.valueOf(Math.max(0, reserveTokens)),
            String.valueOf(Math.max(0, reserveCostMicros)),
            String.valueOf(usedTokensOf(quota)),
            String.valueOf(usedCostMicrosOf(quota)),
            String.valueOf(Math.max(1, ttlSeconds)),
            String.valueOf(RESERVATION_TTL_SECONDS));
        return parseReserveResult(result, traceId, quota.getQuotaId());
    }

    @Override
    public void settle(String traceId, AiQuota quota, long actualTokens, long actualCostMicros, long ttlSeconds) {
        String rtKey = RT_PREFIX + quota.getQuotaId();
        String resvKey = RESV_PREFIX + traceId;
        redisTemplate.execute(SETTLE, List.of(rtKey, resvKey),
            String.valueOf(quota.getQuotaId()),
            String.valueOf(Math.max(0, actualTokens)),
            String.valueOf(Math.max(0, actualCostMicros)),
            String.valueOf(usedTokensOf(quota)),
            String.valueOf(usedCostMicrosOf(quota)),
            String.valueOf(Math.max(1, ttlSeconds)));
    }

    @Override
    public void release(String traceId) {
        redisTemplate.execute(RELEASE, List.of(RESV_PREFIX + traceId), RT_PREFIX);
    }

    @Override
    public void evict(Long quotaId) {
        if (quotaId != null) {
            redisTemplate.delete(RT_PREFIX + quotaId);
        }
    }

    /**
     * 解析预扣脚本返回值
     * <p>
     * 格式为 {@code code;reservedTokens;reservedCost}，code 取值 0 允许、1 Token 超限、2 费用超限。
     * 解析失败不能按「允许」放行：Redis 侧异常或脚本被改坏时若静默放行，配额闸门就形同虚设，
     * 因此空值、未知状态码与非法数字一律记错误日志并按拒绝处理。
     */
    private ReserveResult parseReserveResult(String result, String traceId, Long quotaId) {
        if (result == null || result.isBlank()) {
            log.error("配额预扣脚本返回为空，按拒绝处理 traceId={} quotaId={}", traceId, quotaId);
            throw new ServiceException("配额校验失败，请稍后重试");
        }
        String[] parts = result.split(";");
        int code;
        try {
            code = Integer.parseInt(parts[0].trim());
        } catch (NumberFormatException e) {
            log.error("配额预扣脚本返回值无法解析，按拒绝处理 traceId={} quotaId={} result={}", traceId, quotaId, result);
            throw new ServiceException("配额校验失败，请稍后重试");
        }
        if (code == 1) {
            return ReserveResult.tokenExhausted();
        }
        if (code == 2) {
            return ReserveResult.costExhausted();
        }
        if (code != 0) {
            log.error("配额预扣脚本返回未知状态码，按拒绝处理 traceId={} quotaId={} result={}", traceId, quotaId, result);
            throw new ServiceException("配额校验失败，请稍后重试");
        }
        return ReserveResult.allowed(
            parseReserved(parts, 1, traceId, quotaId, result),
            parseReserved(parts, 2, traceId, quotaId, result));
    }

    private long parseReserved(String[] parts, int index, String traceId, Long quotaId, String raw) {
        if (index >= parts.length) {
            log.error("配额预扣脚本缺少预扣量字段，按拒绝处理 traceId={} quotaId={} result={}", traceId, quotaId, raw);
            throw new ServiceException("配额校验失败，请稍后重试");
        }
        try {
            return Long.parseLong(parts[index].trim());
        } catch (NumberFormatException e) {
            log.error("配额预扣脚本预扣量字段非法，按拒绝处理 traceId={} quotaId={} result={}", traceId, quotaId, raw);
            throw new ServiceException("配额校验失败，请稍后重试");
        }
    }

    private long tokenLimitOf(AiQuota quota) {
        return quota.getTokenLimit() == null ? 0 : Math.max(0, quota.getTokenLimit());
    }

    private long costLimitMicrosOf(AiQuota quota) {
        return toMicros(quota.getCostLimit());
    }

    private long usedTokensOf(AiQuota quota) {
        return quota.getUsedTokens() == null ? 0 : Math.max(0, quota.getUsedTokens());
    }

    private long usedCostMicrosOf(AiQuota quota) {
        return toMicros(quota.getUsedCost());
    }

    /**
     * 金额转微元整数，负数按 0 处理
     */
    public static long toMicros(BigDecimal value) {
        if (value == null || value.signum() <= 0) {
            return 0;
        }
        return value.multiply(MICROS).setScale(0, RoundingMode.HALF_UP).longValue();
    }

}
