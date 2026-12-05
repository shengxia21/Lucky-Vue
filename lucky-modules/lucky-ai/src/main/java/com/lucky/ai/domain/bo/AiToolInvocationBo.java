package com.lucky.ai.domain.bo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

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
     * 申请人（创建者）ID
     */
    private Long createBy;

    /**
     * 申请人所属部门ID
     */
    private Long createDept;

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

    /**
     * 风险等级
     */
    private String riskLevel;

    /**
     * 开始时间
     */
    private LocalDateTime beginTime;

    /**
     * 结束时间
     */
    private LocalDateTime endTime;

}
