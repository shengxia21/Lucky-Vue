package com.lucky.ai.domain.bo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 工具调用记录查询对象
 *
 * @author lucky
 */
@Data
public class AiToolInvocationBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 智能体ID
     */
    private Long agentId;

    /**
     * 工具编码
     */
    private String toolCode;

    /**
     * 状态（pending/approved/rejected/executed/failed）
     */
    private String status;

    /**
     * 链路标识
     */
    private String traceId;

}
