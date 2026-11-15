package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 工具调用记录 ai_tool_invocation
 * <p>
 * 既是审批单，也是工具调用的审计凭证。追加型数据，不继承 BaseEntity。
 *
 * @author lucky
 */
@Data
@TableName("ai_tool_invocation")
public class AiToolInvocation implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 调用ID
     */
    @TableId(value = "invocation_id")
    private Long invocationId;

    /**
     * 链路标识，与对话的 traceId 一致
     */
    private String traceId;

    /**
     * 智能体ID
     */
    private Long agentId;

    /**
     * 智能体编码
     */
    private String agentCode;

    /**
     * 工具编码
     */
    private String toolCode;

    /**
     * 工具名称
     */
    private String toolName;

    /**
     * 调用参数（JSON）
     */
    private String arguments;

    /**
     * 执行结果
     */
    private String result;

    /**
     * 风险等级（low/medium/high）
     */
    private String riskLevel;

    /**
     * 状态（pending/approved/rejected/executed/failed）
     */
    private String status;

    /**
     * 审批人ID
     */
    private Long approverId;

    /**
     * 审批时间
     */
    private LocalDateTime approveTime;

    /**
     * 审批意见
     */
    private String approveRemark;

    /**
     * 失败原因
     */
    private String errorMsg;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
