package com.lucky.common.agent.tool;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 本地工具登记标记
 * <p>
 * 本地工具通过反射调用 Spring Bean 的方法，若不做显式登记，任何配置权限都可能被用来调用
 * 任意 Bean 的公开方法。这里要求提供方类与目标方法都标注本注解：
 * 未标注的 Bean 或方法既不会出现在工具列表里，也无法被 {@code LocalToolExecutor} 调用。
 *
 * @author lucky
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface LocalTool {

}
