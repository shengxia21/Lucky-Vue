package com.lucky.common.agent.constant;

/**
 * 工具接入方式取值
 * <p>
 * 与业务侧字典取值保持一致，但内核不做枚举封闭：
 * 新增接入方式只需补一个执行器并在此集中登记，避免出现裸字符串。
 *
 * @author lucky
 */
public final class ToolTypes {

    /**
     * 通过 HTTP 调用外部接口
     */
    public static final String HTTP = "http";

    /**
     * 本地 Spring Bean 方法
     */
    public static final String LOCAL = "local";

    /**
     * MCP 服务提供的工具
     */
    public static final String MCP = "mcp";

    private ToolTypes() {
    }

}
