package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.agent.execute.ToolExecutorFactory;
import com.lucky.ai.constant.ToolResultLimits;
import com.lucky.ai.domain.AiTool;
import com.lucky.ai.domain.AiToolInvocation;
import com.lucky.ai.domain.bo.AiToolInvocationBo;
import com.lucky.ai.domain.vo.AiToolInvocationVo;
import com.lucky.ai.enums.AiApprovalStatus;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import com.lucky.ai.mapper.AiToolMapper;
import com.lucky.ai.service.IAiToolInvocationService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.satoken.utils.LoginHelper;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * AI 工具调用审批服务实现
 * <p>
 * 审批通过后由系统直接执行工具，不再经过模型。
 * 这样即使对话已经结束，审批结果依然可以被落地执行并留痕。
 * <p>
 * 执行器由 {@link ToolExecutorFactory} 按接入方式创建，http / local / mcp 三类工具走同一条审批链路。
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class AiToolInvocationServiceImpl implements IAiToolInvocationService {

    private final AiToolInvocationMapper invocationMapper;
    private final AiToolMapper toolMapper;
    private final ToolExecutorFactory toolExecutorFactory;

    @Override
    public PageResult<AiToolInvocationVo> queryPage(AiToolInvocationBo bo, PageQuery pageQuery) {
        Page<AiToolInvocationVo> page = invocationMapper.selectPageInvocationList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean approve(Long invocationId, String remark) {
        AiToolInvocation invocation = requirePending(invocationId);
        markApproved(invocation, remark);

        AiTool tool = toolMapper.selectByToolCode(invocation.getToolCode());
        if (tool == null) {
            markResult(invocation, AiApprovalStatus.FAILED, null, "工具已不存在：" + invocation.getToolCode());
            throw new ServiceException("工具已不存在：" + invocation.getToolCode());
        }
        ToolExecutor executor = toolExecutorFactory.create(tool);
        if (executor == null) {
            markResult(invocation, AiApprovalStatus.FAILED, null, "工具接入方式无法识别：" + tool.getToolType());
            throw new ServiceException("工具接入方式无法识别：" + tool.getToolType());
        }

        try {
            ToolExecutionRequest request = ToolExecutionRequest.builder()
                .name(tool.getToolCode())
                .arguments(StringUtils.isBlank(invocation.getArguments()) ? "{}" : invocation.getArguments())
                .build();
            String result = executor.execute(request, null);
            markResult(invocation, AiApprovalStatus.EXECUTED, result, null);
            log.info("审批通过并执行完成 invocationId={} tool={}", invocationId, tool.getToolCode());
            return true;
        } catch (Exception e) {
            log.error("审批通过后执行失败 invocationId={}", invocationId, e);
            markResult(invocation, AiApprovalStatus.FAILED, null, e.getMessage());
            throw new ServiceException("工具执行失败：" + e.getMessage());
        }
    }

    @Override
    public Boolean reject(Long invocationId, String remark) {
        AiToolInvocation invocation = requirePending(invocationId);
        invocation.setStatus(AiApprovalStatus.REJECTED.getCode());
        invocation.setApproverId(currentUserId());
        invocation.setApproveTime(LocalDateTime.now());
        invocation.setApproveRemark(remark);
        return invocationMapper.updateById(invocation) > 0;
    }

    private AiToolInvocation requirePending(Long invocationId) {
        AiToolInvocation invocation = invocationMapper.selectById(invocationId);
        if (invocation == null) {
            throw new ServiceException("审批单不存在：" + invocationId);
        }
        if (!AiApprovalStatus.PENDING.is(invocation.getStatus())) {
            throw new ServiceException("该审批单已处理，当前状态：" + invocation.getStatus());
        }
        return invocation;
    }

    private void markApproved(AiToolInvocation invocation, String remark) {
        invocation.setStatus(AiApprovalStatus.APPROVED.getCode());
        invocation.setApproverId(currentUserId());
        invocation.setApproveTime(LocalDateTime.now());
        invocation.setApproveRemark(remark);
        invocationMapper.updateById(invocation);
    }

    private void markResult(AiToolInvocation invocation, AiApprovalStatus status, String result, String errorMsg) {
        invocation.setStatus(status.getCode());
        if (result != null) {
            invocation.setResult(result.length() <= ToolResultLimits.RECORD_MAX_LENGTH
                ? result : result.substring(0, ToolResultLimits.RECORD_MAX_LENGTH) + "...");
        }
        invocation.setErrorMsg(errorMsg);
        invocationMapper.updateById(invocation);
    }

    private Long currentUserId() {
        try {
            return LoginHelper.getUserId();
        } catch (Exception e) {
            return null;
        }
    }

}
