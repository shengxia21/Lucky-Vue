package com.lucky.common.agent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 工具执行安全边界配置
 * <p>
 * 默认采用最小权限：白名单为空时禁止对应的执行能力，必须由部署方显式配置后才放行。
 * 配置项前缀 {@code lucky.ai.agent}，与应用其余 {@code lucky.ai.*} 配置保持一致。
 *
 * @author lucky
 */
@Data
@ConfigurationProperties(prefix = "lucky.ai.agent")
public class AgentSecurityProperties {

    /**
     * HTTP 工具允许访问的域名白名单，支持 {@code *.example.com} 通配子域；留空表示禁止所有 HTTP 工具调用。
     * <p>
     * 即使命中白名单，解析到回环、私网、链路本地等保留地址时仍会被拒绝。
     */
    private List<String> httpAllowedHosts = new ArrayList<>();

    /**
     * MCP stdio 允许执行的命令白名单，按可执行文件名匹配（如 {@code node}、{@code python}）；留空表示禁止所有 stdio 服务。
     */
    private List<String> stdioAllowedCommands = new ArrayList<>();

    /**
     * MCP stdio 允许使用的工作目录根路径；未配置时不允许 stdio 服务自定义工作目录。
     */
    private List<String> stdioAllowedWorkingDirectories = new ArrayList<>();

}
