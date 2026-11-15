package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI MCP 服务 ai_mcp_server
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_mcp_server")
public class AiMcpServer extends BaseEntity {

    /**
     * 服务ID
     */
    @TableId(value = "server_id")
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

}
