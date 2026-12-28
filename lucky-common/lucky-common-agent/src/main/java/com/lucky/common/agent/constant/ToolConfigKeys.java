package com.lucky.common.agent.constant;

/**
 * 工具调用配置的键名
 * <p>
 * 工具 {@code config} 存的是 JSON，三种执行器各自解析自己关心的键，
 * 键名写错只能在运行期发现，因此集中在此维护。
 *
 * @author lucky
 */
public final class ToolConfigKeys {

    /**
     * HTTP 工具的调用地址，支持 {@code ${参数名}} 占位
     */
    public static final String URL = "url";

    /**
     * 调用方法：http 工具为请求方法，local 工具为 Bean 方法名
     */
    public static final String METHOD = "method";

    /**
     * HTTP 请求头，JSON 对象，值支持 {@code ${参数名}} 占位
     */
    public static final String HEADERS = "headers";

    /**
     * 本地工具对应的 Spring Bean 名称
     */
    public static final String BEAN = "bean";

    /**
     * MCP 工具所属的服务ID
     */
    public static final String SERVER_ID = "serverId";

    /**
     * MCP 侧真实的工具名，留空时取工具编码
     */
    public static final String TOOL_NAME = "toolName";

    private ToolConfigKeys() {
    }

}
