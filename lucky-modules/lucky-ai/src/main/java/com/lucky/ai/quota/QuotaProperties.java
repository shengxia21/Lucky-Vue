package com.lucky.ai.quota;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 配额配置
 * <p>
 * 配额采用「调用前预扣、调用后多退少补」：模型调用前不知道实际 Token 消耗，
 * 先按配置的估算值预扣，拿到真实用量后再结算差额。预扣估算值越大，
 * 并发突发时越不容易穿透额度上限，但占用额度也越保守。
 *
 * @author lucky
 */
@Data
@ConditionalOnAiEnabled
@Component
@ConfigurationProperties(prefix = "lucky.ai.quota")
public class QuotaProperties {

    /**
     * 每次模型调用前预扣的 Token 估算值
     */
    private long reserveTokens = 1024L;

    /**
     * 每次模型调用前预扣的费用估算值（元）
     */
    private BigDecimal reserveCost = new BigDecimal("0.05");

    /**
     * 配额匹配结果本地缓存时长（秒）
     */
    private long cacheTtlSeconds = 5L;

}
