package com.lucky.common.ai.model;

import java.time.Duration;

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
     * 实例缓存键
     * <p>
     * 密钥参与哈希，保证换密钥后能构建新实例，同时避免明文落内存键。
     */
    public String cacheKey() {
        return providerCode + "|" + baseUrl + "|" + modelKey + "|" + Integer.toHexString(apiKey.hashCode());
    }

}
