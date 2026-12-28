package com.lucky.common.agent.execute;

import com.lucky.common.agent.tool.LocalTool;
import com.lucky.common.agent.tool.ToolDefinition;
import com.lucky.common.core.exception.ServiceException;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.context.ApplicationContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 本地工具登记校验
 * <p>
 * 只有 Bean 类与方法都标注 {@link LocalTool} 才允许反射调用，
 * 未登记的 Bean 或方法不能被工具配置"顺手"调用。
 *
 * @author lucky
 */
class LocalToolExecutorTest {

    private ApplicationContext applicationContext;

    @BeforeEach
    void setUp() {
        applicationContext = mock(ApplicationContext.class);
        when(applicationContext.getBean("registeredTool")).thenReturn(new RegisteredTool());
        when(applicationContext.getBean("unregisteredTool")).thenReturn(new UnregisteredTool());
    }

    @Test
    @DisplayName("Bean 与方法都已登记时正常执行并返回结果")
    void executesRegisteredMethod() {
        LocalToolExecutor executor = executor("registeredTool", "queryOrder");

        String result = executor.execute(request("{\"orderId\":\"A1001\"}"), null);

        assertThat(result).isEqualTo("order:A1001");
    }

    @Test
    @DisplayName("Bean 未登记：即使方法标注了 @LocalTool 也不能装配")
    void rejectsUnregisteredBean() {
        assertThatThrownBy(() -> executor("unregisteredTool", "queryOrder"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("Bean 未登记");
    }

    @Test
    @DisplayName("方法未登记：已登记 Bean 上未标注 @LocalTool 的公开方法不能装配")
    void rejectsUnregisteredMethod() {
        assertThatThrownBy(() -> executor("registeredTool", "deleteAll"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("方法未登记");
    }

    @Test
    @DisplayName("方法不存在：给出明确提示且不触发任意方法调用")
    void rejectsMissingMethod() {
        assertThatThrownBy(() -> executor("registeredTool", "dropTable"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("方法不存在");
    }

    @Test
    @DisplayName("本地工具执行失败：抛出业务异常并保留原始异常作为 cause")
    void wrapsFailureWithCause() {
        when(applicationContext.getBean("failingTool")).thenReturn(new FailingTool());
        LocalToolExecutor executor = executor("failingTool", "run");

        assertThatThrownBy(() -> executor.execute(request("{}"), null))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("下游超时")
            .hasCauseInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("JDK 动态代理 Bean：通过代理接口方法调用，不因直接反射目标类方法而失败")
    void invokesJdkProxyBean() {
        ProxyFactory proxyFactory = new ProxyFactory(new ProxyToolImpl());
        proxyFactory.setInterfaces(ProxyTool.class);
        Object proxy = proxyFactory.getProxy();
        when(applicationContext.getBean("proxyTool")).thenReturn(proxy);
        LocalToolExecutor executor = executor("proxyTool", "greet");

        String result = executor.execute(request("{\"name\":\"lucky\"}"), null);

        assertThat(result).isEqualTo("hello:lucky");
    }

    private LocalToolExecutor executor(String bean, String method) {
        ToolDefinition tool = new ToolDefinition("tool-" + method, "工具", "local", "描述", "[]",
            "{\"bean\":\"" + bean + "\",\"method\":\"" + method + "\"}");
        return new LocalToolExecutor(tool, applicationContext);
    }

    private static ToolExecutionRequest request(String arguments) {
        return ToolExecutionRequest.builder().name("test").arguments(arguments).build();
    }

    @LocalTool
    public static class RegisteredTool {

        @LocalTool
        public String queryOrder(String orderId) {
            return "order:" + orderId;
        }

        /**
         * 未标注 @LocalTool，模拟 Bean 上不应暴露给模型的敏感公开方法
         */
        public String deleteAll() {
            return "deleted";
        }

    }

    @LocalTool
    public static class FailingTool {

        @LocalTool
        public String run() {
            throw new IllegalStateException("下游超时");
        }

    }

    public interface ProxyTool {

        String greet(String name);

    }

    @LocalTool
    public static class ProxyToolImpl implements ProxyTool {

        @Override
        @LocalTool
        public String greet(String name) {
            return "hello:" + name;
        }

    }

    public static class UnregisteredTool {

        @LocalTool
        public String queryOrder(String orderId) {
            return "order:" + orderId;
        }

    }

}
