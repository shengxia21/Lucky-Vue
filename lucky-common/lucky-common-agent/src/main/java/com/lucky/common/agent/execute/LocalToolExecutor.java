package com.lucky.common.agent.execute;

import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.lucky.common.agent.tool.LocalTool;
import com.lucky.common.agent.constant.ToolConfigKeys;
import com.lucky.common.agent.tool.ToolDefinition;
import com.lucky.common.agent.constant.ToolResultLimits;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.convert.ConversionService;
import org.springframework.core.convert.support.DefaultConversionService;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 本地 Bean 工具执行器
 * <p>
 * 把模型的调用参数映射到 Spring Bean 的方法入参上，{@code config} 只需声明两个键：
 * <pre>
 * {"bean": "orderService", "method": "queryOrder"}
 * </pre>
 * 参数按名字匹配方法形参，JSON 中缺省的参数传 null（基本类型会报错）；
 * 类型转换交给 Spring 的 ConversionService，因此字符串转数字、枚举都能直接生效。
 * <p>
 * 同名方法存在重载时优先按参数个数精确匹配，仍无法区分则直接报错，
 * 避免"调到了另一个重载"这种难以排查的问题。
 * <p>
 * 安全边界：只允许调用显式登记的本地工具——Bean 类与目标方法都必须标注 {@link LocalTool}，
 * 否则即使配置了 bean / method 也会被拒绝，防止配置权限被滥用为任意 Bean 方法反射调用。
 *
 * @author lucky
 */
@Slf4j
public class LocalToolExecutor implements ToolExecutor {

    private static final ParameterNameDiscoverer PARAMETER_NAME_DISCOVERER = new DefaultParameterNameDiscoverer();

    private static final ConversionService CONVERSION_SERVICE = DefaultConversionService.getSharedInstance();

    private final ToolDefinition tool;

    private final ApplicationContext applicationContext;

    public LocalToolExecutor(ToolDefinition tool, ApplicationContext applicationContext) {
        this.tool = tool;
        this.applicationContext = applicationContext;
        validateRegistration();
    }

    /**
     * 装配时校验登记情况：Bean 存在、Bean 类已标注 {@link LocalTool}，且存在同名且已标注的公开方法
     * <p>
     * 校验不通过直接抛出，由装配层决定跳过该工具——未登记的本地工具不会出现在模型可见的工具列表中。
     */
    private void validateRegistration() {
        JSONObject config = parseConfig();
        String beanName = config.getStr(ToolConfigKeys.BEAN);
        String methodName = config.getStr(ToolConfigKeys.METHOD);
        if (StringUtils.isBlank(beanName) || StringUtils.isBlank(methodName)) {
            throw new ServiceException("本地工具未配置 bean 或 method：" + tool.code());
        }
        Object bean = resolveBean(beanName);
        Class<?> targetClass = AopUtils.getTargetClass(bean);
        if (!AnnotatedElementUtils.hasAnnotation(targetClass, LocalTool.class)) {
            throw new ServiceException("本地工具 Bean 未登记（缺少 @LocalTool）：" + beanName);
        }
        boolean methodExists = false;
        for (Method method : targetClass.getMethods()) {
            if (!method.getName().equals(methodName) || method.isBridge() || method.isSynthetic()) {
                continue;
            }
            methodExists = true;
            if (AnnotatedElementUtils.hasAnnotation(method, LocalTool.class)) {
                return;
            }
        }
        if (methodExists) {
            throw new ServiceException("本地工具方法未登记（缺少 @LocalTool）："
                + targetClass.getSimpleName() + "#" + methodName);
        }
        throw new ServiceException("本地工具方法不存在：" + targetClass.getSimpleName() + "#" + methodName);
    }

    @Override
    public String execute(ToolExecutionRequest request, Object memoryId) {
        JSONObject config = parseConfig();
        String beanName = config.getStr(ToolConfigKeys.BEAN);
        String methodName = config.getStr(ToolConfigKeys.METHOD);
        if (StringUtils.isBlank(beanName) || StringUtils.isBlank(methodName)) {
            throw new ServiceException("本地工具未配置 bean 或 method：" + tool.code());
        }

        JSONObject args = parseArguments(request);
        Object bean = resolveBean(beanName);
        Class<?> targetClass = AopUtils.getTargetClass(bean);
        if (!AnnotatedElementUtils.hasAnnotation(targetClass, LocalTool.class)) {
            throw new ServiceException("本地工具 Bean 未登记（缺少 @LocalTool）：" + beanName);
        }
        Method method = resolveMethod(targetClass, methodName, args.size());
        Object[] values = bindArguments(method, args);

        long startAt = System.currentTimeMillis();
        try {
            Object result = method.invoke(bean, values);
            log.debug("本地工具执行完成 tool={} bean={}#{} 耗时={}ms",
                tool.code(), beanName, methodName, System.currentTimeMillis() - startAt);
            return truncate(toResultText(result));
        } catch (InvocationTargetException e) {
            Throwable cause = e.getTargetException();
            log.warn("本地工具执行失败 tool={} bean={}#{} reason={}",
                tool.code(), beanName, methodName, cause.getMessage());
            // 不再加「工具执行失败」前缀，外层审批/审计执行器会统一包装
            String message = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
            throw new ServiceException(message);
        } catch (IllegalAccessException e) {
            throw new ServiceException("本地工具方法不可访问：" + beanName + "#" + methodName);
        }
    }

    /**
     * 解析调用配置，配置非法时直接报错，避免静默失败
     */
    private JSONObject parseConfig() {
        try {
            return JSONUtil.parseObj(StringUtils.isBlank(tool.config()) ? "{}" : tool.config());
        } catch (Exception e) {
            throw new ServiceException("工具配置格式非法：" + tool.code());
        }
    }

    /**
     * 解析模型给出的调用参数，空串按无参处理
     */
    private JSONObject parseArguments(ToolExecutionRequest request) {
        String arguments = StringUtils.isBlank(request.arguments()) ? "{}" : request.arguments();
        try {
            return JSONUtil.parseObj(arguments);
        } catch (Exception e) {
            throw new ServiceException("参数格式非法，应为 JSON 对象：" + arguments);
        }
    }

    /**
     * 按名称取 Bean，名称写错时给出可读提示
     */
    private Object resolveBean(String beanName) {
        try {
            return applicationContext.getBean(beanName);
        } catch (Exception e) {
            throw new ServiceException("本地工具 Bean 不存在：" + beanName);
        }
    }

    /**
     * 定位目标方法：只保留标注了 {@link LocalTool} 的方法，再按名称与参数个数精确匹配
     */
    private Method resolveMethod(Class<?> targetClass, String methodName, int argCount) {
        List<Method> candidates = new ArrayList<>();
        boolean nameExists = false;
        for (Method method : targetClass.getMethods()) {
            // 跳过泛型桥接方法与编译器合成方法，避免误命中
            if (!method.getName().equals(methodName) || method.isBridge() || method.isSynthetic()) {
                continue;
            }
            nameExists = true;
            if (AnnotatedElementUtils.hasAnnotation(method, LocalTool.class)) {
                candidates.add(method);
            }
        }
        if (candidates.isEmpty()) {
            if (nameExists) {
                throw new ServiceException("本地工具方法未登记（缺少 @LocalTool）："
                    + targetClass.getSimpleName() + "#" + methodName);
            }
            throw new ServiceException("本地工具方法不存在：" + targetClass.getSimpleName() + "#" + methodName);
        }
        for (Method candidate : candidates) {
            if (candidate.getParameterCount() == argCount) {
                return candidate;
            }
        }
        if (candidates.size() == 1) {
            return candidates.get(0);
        }
        throw new ServiceException("本地工具方法存在重载且无法按参数个数区分："
            + targetClass.getSimpleName() + "#" + methodName);
    }

    /**
     * 按形参名绑定实参，缺省传 null，类型不匹配直接报错
     */
    private Object[] bindArguments(Method method, JSONObject args) {
        Class<?>[] types = method.getParameterTypes();
        String[] names = PARAMETER_NAME_DISCOVERER.getParameterNames(method);
        Object[] values = new Object[types.length];
        for (int i = 0; i < types.length; i++) {
            String name = names == null || i >= names.length ? null : names[i];
            Object raw = name == null ? null : args.get(name);
            values[i] = convert(raw, types[i], name);
        }
        return values;
    }

    /**
     * 单参数转换，基本类型缺参时报错而不是塞 null
     */
    private Object convert(Object raw, Class<?> type, String name) {
        if (raw == null) {
            if (type.isPrimitive()) {
                throw new ServiceException("缺少必填参数：" + name);
            }
            return null;
        }
        if (type.isInstance(raw)) {
            return raw;
        }
        try {
            return CONVERSION_SERVICE.convert(raw, type);
        } catch (Exception e) {
            throw new ServiceException("参数类型不匹配：" + name);
        }
    }

    /**
     * 结果转文本：字符与数字直接输出，其余按 JSON 序列化，便于模型理解
     */
    private String toResultText(Object result) {
        if (result == null) {
            return "";
        }
        if (result instanceof CharSequence || result instanceof Number
            || result instanceof Boolean || result instanceof Character) {
            return String.valueOf(result);
        }
        return JSONUtil.toJsonStr(result);
    }

    private String truncate(String value) {
        return value.length() <= ToolResultLimits.EXECUTOR_MAX_LENGTH
            ? value : value.substring(0, ToolResultLimits.EXECUTOR_MAX_LENGTH) + "...(truncated)";
    }

}
