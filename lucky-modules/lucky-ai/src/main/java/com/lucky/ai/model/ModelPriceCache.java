package com.lucky.ai.model;

import com.lucky.ai.domain.AiModel;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.config.ConditionalOnAiEnabled;
import com.lucky.common.core.utils.cache.TtlLruCache;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * 模型计价
 * <p>
 * 单价按千 Token 配在 {@code ai_model} 上，调用频次高、价格变动少，因此按模型ID缓存。
 * 缓存带来的代价是「调价要能立刻生效」：模型配置变更时必须调用 {@link #evictAll()}，
 * 否则成本会一直按旧价累计，直到缓存条目过期或应用重启——这种偏差不会报错，只会让账单悄悄错掉。
 * <p>
 * 缓存采用带 TTL 的 LRU：配置变更的广播失效是主路径，TTL 兜底广播丢失后最迟一个周期内自愈。
 * <p>
 * 计价口径：输入、输出分别按各自的千 Token 单价计算后相加，结果保留 6 位小数（元）。
 * 未配置单价或模型不存在时按 0 处理，不让计费异常影响调用主流程。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Component
@RequiredArgsConstructor
public class ModelPriceCache {

    /**
     * 千 Token 换算基数
     */
    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);

    private static final int CACHE_LIMIT = 200;

    /**
     * 单价缓存有效期（毫秒）：模型配置变更会广播失效，这里兜底广播丢失的情况
     */
    private static final long PRICE_CACHE_TTL_MILLIS = 5 * 60_000L;

    private static final int COST_SCALE = 6;

    private final AiModelMapper modelMapper;

    private final TtlLruCache<Long, ModelPrice> cache =
        new TtlLruCache<>(CACHE_LIMIT, PRICE_CACHE_TTL_MILLIS);

    /**
     * 计算一次调用的成本
     *
     * @param modelId          模型ID
     * @param promptTokens     输入 Token
     * @param completionTokens 输出 Token
     * @return 成本（元），未知模型返回 0
     */
    public BigDecimal cost(Long modelId, int promptTokens, int completionTokens) {
        ModelPrice price = priceOf(modelId);
        if (price == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal input = BigDecimal.valueOf(promptTokens)
            .divide(THOUSAND, COST_SCALE, RoundingMode.HALF_UP).multiply(price.input());
        BigDecimal output = BigDecimal.valueOf(completionTokens)
            .divide(THOUSAND, COST_SCALE, RoundingMode.HALF_UP).multiply(price.output());
        return input.add(output).setScale(COST_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * 清空全部缓存
     * <p>
     * 由模型配置变更方调用。用 evictAll 而不是逐个 evict，是因为批量删除、厂商级联等
     * 场景难以精确知道影响了哪些模型，而重建一次的成本只是一条按主键的查询。
     */
    public void evictAll() {
        cache.clear();
    }

    /**
     * 清除单个模型的缓存
     *
     * @param modelId 模型ID
     */
    public void evict(Long modelId) {
        if (modelId != null) {
            cache.invalidate(modelId);
        }
    }

    /**
     * 读取单价，未命中时回源
     */
    private ModelPrice priceOf(Long modelId) {
        if (modelId == null) {
            return null;
        }
        return cache.getOrLoad(modelId, () -> loadPrice(modelId));
    }

    private ModelPrice loadPrice(Long modelId) {
        AiModel model = modelMapper.selectById(modelId);
        if (model == null) {
            return null;
        }
        return new ModelPrice(
            model.getInputPrice() == null ? BigDecimal.ZERO : model.getInputPrice(),
            model.getOutputPrice() == null ? BigDecimal.ZERO : model.getOutputPrice()
        );
    }

    /**
     * 模型单价（元/千 Token）
     */
    private record ModelPrice(BigDecimal input, BigDecimal output) {

    }

}
