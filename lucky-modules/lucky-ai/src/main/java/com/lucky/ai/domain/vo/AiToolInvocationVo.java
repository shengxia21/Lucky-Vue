package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiToolInvocation;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 工具调用记录视图对象 ai_tool_invocation
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiToolInvocation.class)
public class AiToolInvocationVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 调用ID
     */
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
     * 创建者，即发起对话的用户（申请人）ID
     */
    private Long createBy;

    /**
     * 创建部门，即申请人所属部门ID
     */
    private Long createDept;

    /**
     * 申请人昵称，由服务端按当前页批量回填
     */
    private String userName;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
