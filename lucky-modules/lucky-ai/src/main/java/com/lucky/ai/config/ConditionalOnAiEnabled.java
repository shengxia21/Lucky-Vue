package com.lucky.ai.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * AI 业务模块 Bean 装配开关
 * <p>
 * 与内核自动装配 {@code AiAutoConfiguration} 使用同一个属性：{@code lucky.ai.enabled}。
 * 关闭 AI 能力时，本模块的控制器、服务、执行器与缓存全部不注册，
 * 避免它们依赖的内核 Bean（网关、模型工厂等）缺失导致应用启动失败；
 * 其他业务模块通过 {@code ObjectProvider<AiAssistService>} 取不到实现时按「AI 未接入」降级。
 *
 * @author lucky
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ConditionalOnProperty(prefix = "lucky.ai", name = "enabled", havingValue = "true", matchIfMissing = true)
public @interface ConditionalOnAiEnabled {

}
