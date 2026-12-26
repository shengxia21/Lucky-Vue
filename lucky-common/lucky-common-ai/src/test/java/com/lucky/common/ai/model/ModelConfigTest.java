package com.lucky.common.ai.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 模型实例缓存键完整性
 * <p>
 * 缓存键必须覆盖构建模型实例会用到的全部运行参数，任一参数变化都要产生新键，
 * 否则直接改库或跨节点读取新配置时仍会命中旧实例。
 *
 * @author lucky
 */
class ModelConfigTest {

    @Test
    @DisplayName("采样温度、最大输出、超时、日志开关、密钥、地址与模型变化都会产生不同的缓存键")
    void cacheKeyCoversAllRuntimeParameters() {
        ModelConfig base = config(null, null, null, false, "sk-old");

        assertThat(base.cacheKey())
            .isNotEqualTo(with(base, "temperature", config(0.2, null, null, false, "sk-old")))
            .isNotEqualTo(with(base, "maxTokens", config(null, 1024, null, false, "sk-old")))
            .isNotEqualTo(with(base, "timeout", config(null, null, Duration.ofSeconds(120), false, "sk-old")))
            .isNotEqualTo(with(base, "logRequests", config(null, null, null, true, "sk-old")))
            .isNotEqualTo(with(base, "apiKey", config(null, null, null, false, "sk-new")));
        assertThat(new ModelConfig(1L, 2L, "openai", "https://api.example.com/v1", "sk-test",
            "gpt-4o-mini", null, null, Duration.ofSeconds(30), false).cacheKey())
            .isNotEqualTo(new ModelConfig(1L, 2L, "openai", "https://api.example.com/v2", "sk-test",
                "gpt-4o-mini", null, null, Duration.ofSeconds(30), false).cacheKey());
    }

    @Test
    @DisplayName("相同配置得到相同缓存键，密钥不以明文出现在缓存键中")
    void sameConfigProducesSameKeyWithoutPlainSecret() {
        ModelConfig first = config(0.7, 2048, Duration.ofSeconds(30), false, "sk-secret-value");
        ModelConfig same = config(0.7, 2048, Duration.ofSeconds(30), false, "sk-secret-value");
        ModelConfig nullTimeout = config(null, null, null, false, "sk-secret-value");

        assertThat(first.cacheKey()).isEqualTo(same.cacheKey());
        assertThat(first.cacheKey()).doesNotContain("sk-secret-value");
        assertThat(nullTimeout.cacheKey()).isNotBlank();
    }

    private static String with(ModelConfig base, String field, ModelConfig changed) {
        assertThat(changed.cacheKey()).as(field).isNotEqualTo(base.cacheKey());
        return changed.cacheKey();
    }

    private static ModelConfig config(Double temperature, Integer maxTokens, Duration timeout,
                                      boolean logRequests, String apiKey) {
        return new ModelConfig(1L, 2L, "openai", "https://api.example.com/v1", apiKey,
            "gpt-4o-mini", temperature, maxTokens, timeout, logRequests);
    }

}
