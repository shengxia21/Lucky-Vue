package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiMcpServer;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI MCP 服务视图对象 ai_mcp_server
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiMcpServer.class)
public class AiMcpServerVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 服务ID
     */
    private Long serverId;

    /**
     * 服务编码
     */
    private String serverCode;

    /**
     * 服务名称
     */
    private String serverName;

    /**
     * 传输方式（http/stdio）
     */
    private String transport;

    /**
     * 连接地址或启动命令
     */
    private String endpoint;

    /**
     * 请求头（JSON）
     */
    private String headers;

    /**
     * 状态（0正常 1停用）
     */
    private String status;

    /**
     * 备注
     */
    private String remark;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
