package com.lucky.ai.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * MCP 服务传输方式
 * <p>
 * 与字典 {@code ai_mcp_transport} 一一对应：http 走 Streamable HTTP 连接远程服务，
 * stdio 以子进程方式拉起本地服务。
 * <p>
 * 命名带 {@code Type} 后缀是为了与 LangChain4j 的 {@code McpTransport} 接口区分，
 * 后者是连接实现，本枚举是配置取值。历史数据存在大小写混写，比较一律忽略大小写。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum McpTransportType implements DictEnum {

    /**
     * Streamable HTTP，连接远程 MCP 服务
     */
    HTTP("http", "HTTP"),

    /**
     * 标准输入输出，拉起本地子进程
     */
    STDIO("stdio", "STDIO");

    private final String code;

    private final String label;

    /**
     * 解析取值，非法值返回 null 交由调用方决策
     *
     * @param code 字典取值
     * @return 传输方式，未知时返回 null
     */
    public static McpTransportType ofNullable(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (McpTransportType transport : values()) {
            if (transport.code.equalsIgnoreCase(code.trim())) {
                return transport;
            }
        }
        return null;
    }

    /**
     * 判断给定取值是否属于当前传输方式
     *
     * @param code 字典取值
     * @return 是否匹配
     */
    public boolean is(String code) {
        return code != null && this.code.equalsIgnoreCase(code.trim());
    }

}
