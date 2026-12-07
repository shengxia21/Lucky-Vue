package com.lucky.common.agent.mcp;

/**
 * MCP 服务定义
 * <p>
 * 建立连接只需要编码、传输方式、地址与请求头，与持久化实体解耦。
 * 传输方式取值：{@code http}（Streamable HTTP）与 {@code stdio}（本地子进程）。
 *
 * @param code     服务编码，同时作为连接缓存键
 * @param transport 传输方式
 * @param endpoint 服务地址或启动命令
 * @param headers  附加请求头 JSON，仅 HTTP 传输使用
 * @author lucky
 */
public record McpServerDefinition(String code, String transport, String endpoint, String headers) {

}
