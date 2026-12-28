package com.lucky.ai.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * MCP 工具预览信息
 * <p>
 * 配置页用来确认 MCP 服务连接是否正常、能返回哪些工具，只暴露名称与描述。
 *
 * @author lucky
 */
@Data
public class McpToolVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 工具名称
     */
    private String name;

    /**
     * 工具描述，服务未返回描述时为空字符串
     */
    private String description;

}
