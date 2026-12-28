package com.lucky.common.ai.model;

import java.time.Duration;
import java.util.Objects;

/**
 * 模型运行时配置
 * <p>
 * 由业务层从数据库组装后传入内核，内核不感知持久化实现。
 *
 * @param modelId      模型主键
 * @param providerId   厂商标识
 * @param providerCode 厂商编码
 * @param baseUrl      接口地址
 * @param apiKey       访问密钥
 * @param modelKey     厂商模型标识，如 deepseek-flash
 * @param temperature  采样温度，为空时使用厂商默认值
 * @param maxTokens    最大输出 Token，为空时使用厂商默认值
 * @param timeout      请求超时
 * @param logRequests  是否打印请求日志
 * @author lucky
 */
public record ModelConfig(
    Long modelId,
    Long providerId,
    String providerCode,
    String baseUrl,
    String apiKey,
    String modelKey,
    Double temperature,
    Integer maxTokens,
    Duration timeout,
    boolean logRequests
) {

    /**
     * 按数据库配置组装典型模型配置：未指定超时与请求日志时使用全局默认
     * <p>
     * 用工厂方法代替末尾传 {@code null, false} 的位置参数构造，避免参数顺序看错或后续新增字段时错位。
     *
     * @param modelId      模型主键
     * @param providerId   厂商标识
     * @param providerCode 厂商编码
     * @param baseUrl      接口地址
     * @param apiKey       访问密钥
     * @param modelKey     厂商模型标识
     * @param temperature  采样温度，可为空
     * @param maxTokens    最大输出 Token，可为空
     * @return 模型配置
     */
    public static ModelConfig of(Long modelId, Long providerId, String providerCode, String baseUrl,
                                 String apiKey, String modelKey, Double temperature, Integer maxTokens) {
        return new ModelConfig(modelId, providerId, providerCode, baseUrl, apiKey, modelKey,
            temperature, maxTokens, null, false);
    }

    /**
     * 实例缓存键
     * <p>
     * 覆盖构建模型实例时会用到的全部运行参数：连接信息、密钥、采样温度、最大输出 Token、
     * 超时与请求日志开关。任一参数变更都必须产生新键，否则直接改库后仍会命中旧实例，
     * 配置改了却不生效。密钥只参与哈希，避免明文落内存键。
     */
    public String cacheKey() {
        return providerCode + "|" + baseUrl + "|" + modelKey + "|" + Integer.toHexString(Objects.hashCode(apiKey))
            + "|" + temperature + "|" + maxTokens + "|"
            + (timeout == null ? "" : timeout.toMillis()) + "|" + logRequests;
    }

}
