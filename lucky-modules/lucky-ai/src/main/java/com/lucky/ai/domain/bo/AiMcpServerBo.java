package com.lucky.ai.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import com.lucky.ai.domain.AiMcpServer;
import com.lucky.common.core.validate.AddGroup;
import com.lucky.common.core.validate.EditGroup;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI MCP 服务业务对象 ai_mcp_server
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiMcpServer.class, reverseConvertGenerate = false)
public class AiMcpServerBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 服务ID
     */
    @NotNull(message = "服务ID不能为空", groups = EditGroup.class)
    private Long serverId;

    /**
     * 服务编码
     */
    @NotBlank(message = "服务编码不能为空", groups = {AddGroup.class, EditGroup.class})
    private String serverCode;

    /**
     * 服务名称
     */
    @NotBlank(message = "服务名称不能为空", groups = {AddGroup.class, EditGroup.class})
    private String serverName;

    /**
     * 传输方式（http/stdio）
     */
    private String transport;

    /**
     * 连接地址或启动命令
     */
    @NotBlank(message = "连接地址不能为空", groups = {AddGroup.class, EditGroup.class})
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
