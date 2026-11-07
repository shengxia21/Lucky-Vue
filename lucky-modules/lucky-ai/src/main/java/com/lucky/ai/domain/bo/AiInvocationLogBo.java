package com.lucky.ai.domain.bo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 调用日志查询对象
 *
 * @author lucky
 */
@Data
public class AiInvocationLogBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 业务场景
     */
    private String scene;

    /**
     * 模型ID
     */
    private Long modelId;

    /**
     * 状态（0成功 1失败）
     */
    private String status;

    /**
     * 链路标识
     */
    private String traceId;

}
