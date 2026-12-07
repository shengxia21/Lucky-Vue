package com.lucky.ai.agent.execute;

import com.lucky.ai.agent.support.ToolExecutionContext;
import com.lucky.common.ai.event.ToolEventTypes;
import com.lucky.common.agent.tool.ToolResultLimits;
import com.lucky.ai.support.AiUserContext;
import com.lucky.ai.support.EvalExecutionMarker;
import com.lucky.ai.domain.AiTool;
import com.lucky.ai.domain.AiToolInvocation;
import com.lucky.ai.enums.AiApprovalStatus;
import com.lucky.ai.enums.ToolRiskLevel;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.extern.slf4j.Slf4j;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 带管控的工具执行器
 * <p>
 * 在真实执行器外再包一层，承担三件事：
 * 高风险拦截并生成审批单、工具调用过程推送、每次调用落审计。
 * <p>
 * 拦截时返回的是「提示文本」而不是抛异常——模型会据此组织回复告知用户，
 * 对话不中断，用户也能看到审批单号。
 *
 * @author lucky
 */
@Slf4j
public class GuardedToolExecutor implements ToolExecutor {

    /**
     * 对应 ai_tool_invocation.tool_name 的列宽
     */
    private static final int TOOL_NAME_MAX_LENGTH = 128;

    /**
     * 对应 ai_tool_invocation.error_msg 的列宽
     */
    private static final int ERROR_MSG_MAX_LENGTH = 1000;

    private final String toolCode;

    private final String toolName;

    private final ToolExecutor delegate;

    private final ToolRiskLevel riskLevel;

    private final AiToolInvocationMapper invocationMapper;

    public GuardedToolExecutor(AiTool tool, ToolExecutor delegate,
                               ToolRiskLevel riskLevel, AiToolInvocationMapper invocationMapper) {
        this(tool.getToolCode(), tool.getToolName(), delegate, riskLevel, invocationMapper);
    }

    /**
     * 供 MCP 等无数据库记录的工具使用
     */
    public GuardedToolExecutor(String toolCode, String toolName, ToolExecutor delegate,
                               ToolRiskLevel riskLevel, AiToolInvocationMapper invocationMapper) {
        this.toolCode = toolCode;
        this.toolName = toolName;
        this.delegate = delegate;
        this.riskLevel = riskLevel;
        this.invocationMapper = invocationMapper;
    }

    @Override
    public String execute(ToolExecutionRequest request, Object memoryId) {
        // 用户已关闭页面：后续工具一律不执行。
        // 尤其是写操作——没人会看到结果，却可能已经改动了业务数据。
        ToolExecutionContext.Context context = ToolExecutionContext.get();
        if (context != null && context.isCancelled()) {
            log.info("对话已取消，跳过工具调用 tool={}", toolCode);
            return "[已取消] 用户中断了本次对话，工具「" + nullSafe(toolName) + "」未执行。";
        }

        ToolExecutionContext.emit(ToolEventTypes.CALL, toolCode, Map.of(
            "toolName", nullSafe(toolName),
            "arguments", nullSafe(request.arguments()),
            "riskLevel", riskLevel.getCode()
        ));

        if (riskLevel.requireApproval()) {
            if (EvalExecutionMarker.isActive()) {
                return "[评测环境] 工具「" + nullSafe(toolName)
                    + "」属于高风险操作，需人工审批，评测中不执行。";
            }
            Long invocationId = savePending(request);
            ToolExecutionContext.emit(ToolEventTypes.APPROVAL, toolCode, Map.of(
                "invocationId", invocationId,
                "toolName", nullSafe(toolName)
            ));
            return "[需人工确认] 工具「" + toolName + "」属于高风险操作，已提交审批（单号 "
                + invocationId + "）。请不要假设执行结果，在回复中告知用户：操作已提交，等待管理员审批后执行。";
        }

        long startAt = System.currentTimeMillis();
        try {
            String result = delegate.execute(request, memoryId);
            long latency = System.currentTimeMillis() - startAt;
            record(request, result, AiApprovalStatus.EXECUTED, null);
            ToolExecutionContext.emit(ToolEventTypes.RESULT, toolCode, Map.of(
                "result", truncate(result),
                "latencyMs", latency
            ));
            return result;
        } catch (Exception e) {
            long latency = System.currentTimeMillis() - startAt;
            record(request, null, AiApprovalStatus.FAILED, e.getMessage());
            ToolExecutionContext.emit(ToolEventTypes.RESULT, toolCode, Map.of(
                "result", "执行失败：" + e.getMessage(),
                "latencyMs", latency
            ));
            return "工具执行失败：" + e.getMessage();
        }
    }

    /**
     * 高风险调用生成审批单，等待人工确认
     */
    private Long savePending(ToolExecutionRequest request) {
        AiToolInvocation invocation = new AiToolInvocation();
        ToolExecutionContext.Context context = ToolExecutionContext.get();
        if (context != null) {
            invocation.setTraceId(context.traceId());
            invocation.setAgentId(context.agentId());
            invocation.setAgentCode(context.agentCode());
        }
        invocation.setToolCode(toolCode);
        invocation.setToolName(truncateAudit(toolName, TOOL_NAME_MAX_LENGTH));
        invocation.setArguments(request.arguments());
        invocation.setRiskLevel(riskLevel.getCode());
        invocation.setStatus(AiApprovalStatus.PENDING.getCode());
        invocation.setCreateTime(LocalDateTime.now());
        fillRequester(invocation);
        try {
            invocationMapper.insert(invocation);
        } catch (Exception e) {
            log.error("审批单写入失败，按拒绝处理 tool={}", toolCode, e);
            return -1L;
        }
        return invocation.getInvocationId();
    }

    /**
     * 记录发起人
     * <p>
     * 对话在线程池里执行，BaseEntity 的自动填充拿不到登录态，会把创建者写成 -1。
     * 用户上下文由请求线程快照后带进异步线程，从这里取到的才是真正的申请人。
     */
    private void fillRequester(AiToolInvocation invocation) {
        AiUserContext user = AiUserContext.capture();
        if (user.userId() == null) {
            return;
        }
        invocation.setCreateBy(user.userId());
        invocation.setCreateDept(user.deptId());
    }

    /**
     * 非审批类调用直接落审计记录
     */
    private void record(ToolExecutionRequest request, String result,
                        AiApprovalStatus status, String errorMsg) {
        try {
            AiToolInvocation invocation = new AiToolInvocation();
            ToolExecutionContext.Context context = ToolExecutionContext.get();
            if (context != null) {
                invocation.setTraceId(context.traceId());
                invocation.setAgentId(context.agentId());
                invocation.setAgentCode(context.agentCode());
            }
            invocation.setToolCode(toolCode);
            invocation.setToolName(truncateAudit(toolName, TOOL_NAME_MAX_LENGTH));
            invocation.setArguments(request.arguments());
            invocation.setResult(result == null ? null : truncate(result));
            invocation.setRiskLevel(riskLevel.getCode());
            invocation.setStatus(status.getCode());
            invocation.setErrorMsg(truncateAudit(errorMsg, ERROR_MSG_MAX_LENGTH));
            invocation.setCreateTime(LocalDateTime.now());
            fillRequester(invocation);
            invocationMapper.insert(invocation);
        } catch (Exception e) {
            log.error("工具审计写入失败，不影响主流程 tool={}", toolCode, e);
        }
    }

    private String truncate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= ToolResultLimits.RECORD_MAX_LENGTH
            ? value : value.substring(0, ToolResultLimits.RECORD_MAX_LENGTH) + "...";
    }

    /**
     * 按数据库列宽截断审计字段
     * <p>
     * MCP 工具没有独立的显示名，装配时直接把工具描述当作 toolName，
     * 而描述长度不受 128 字符约束。超长会导致整条记录插入失败，
     * 调用记录随之丢失，因此落库前统一截断。
     *
     * @param value     原始值
     * @param maxLength 列宽
     */
    private String truncateAudit(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength - 3) + "...";
    }

    private String nullSafe(String value) {
        return value == null ? "" : value;
    }

}
