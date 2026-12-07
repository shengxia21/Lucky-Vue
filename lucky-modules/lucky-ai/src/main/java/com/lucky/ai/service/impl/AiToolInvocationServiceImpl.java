package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.dev33.satoken.stp.StpUtil;
import com.lucky.ai.agent.execute.ToolExecutorFactory;
import com.lucky.common.agent.tool.ToolResultLimits;
import com.lucky.ai.domain.AiTool;
import com.lucky.ai.domain.AiToolInvocation;
import com.lucky.ai.domain.bo.AiToolInvocationBo;
import com.lucky.ai.domain.vo.AiToolInvocationVo;
import com.lucky.ai.enums.AiApprovalStatus;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import com.lucky.ai.mapper.AiToolMapper;
import com.lucky.ai.service.IAiToolInvocationService;
import com.lucky.ai.support.AiUserContext;
import com.lucky.ai.support.ResourceGrantChecker;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.satoken.utils.LoginHelper;
import com.lucky.system.api.UserService;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AI 工具调用审批服务实现
 * <p>
 * 审批通过后由系统直接执行工具，不再经过模型。
 * 这样即使对话已经结束，审批结果依然可以被落地执行并留痕。
 * <p>
 * 执行器由 {@link ToolExecutorFactory} 按接入方式创建，http / local / mcp 三类工具走同一条审批链路。
 * <p>
 * 审批人的范围由三条线共同约束：角色数据范围决定能看到哪些申请人的审批单（部门维度或仅本人），
 * 工具权限（{@code ai_tool.permission}）决定能不能执行这个工具，
 * 智能体的资源授权决定能不能处理这个智能体的审批单。审批通过等于审批人「代为执行」，
 * 任一条不满足都不能放行，否则持有审批权限就能绕过资源授权使用任意智能体的高风险工具，
 * 或者越过数据范围审批别的部门的单子。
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
    private final ResourceGrantChecker resourceGrantChecker;
    private final UserService userService;

    @Override
    public PageResult<AiToolInvocationVo> queryPage(AiToolInvocationBo bo, PageQuery pageQuery) {
        // 列表与 approve / reject 用同一口径：只给审批人看自己有权处理的审批单，避免「看得见、批不了」
        Set<Long> visibleAgentIds = visibleAgentIds();
        if (visibleAgentIds != null && visibleAgentIds.isEmpty()) {
            return PageResult.build(List.of(), 0);
        }
        Page<AiToolInvocationVo> page = invocationMapper.selectPageInvocationList(pageQuery.build(), bo, visibleAgentIds);
        fillUserName(page.getRecords());
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean approve(Long invocationId, String remark) {
        AiToolInvocation invocation = requireOperable(invocationId);

        AiTool tool = toolMapper.selectByToolCode(invocation.getToolCode());
        if (tool == null) {
            markResult(invocation, AiApprovalStatus.FAILED, null, "工具已不存在：" + invocation.getToolCode());
            throw new ServiceException("工具已不存在：" + invocation.getToolCode());
        }
        // 先校验再改状态：校验失败时审批单应保持待处理，而不是留下「已通过未执行」的脏状态
        assertToolPermission(tool);
        markApproved(invocation, remark);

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
        AiToolInvocation invocation = requireOperable(invocationId);
        invocation.setStatus(AiApprovalStatus.REJECTED.getCode());
        invocation.setApproverId(currentUserId());
        invocation.setApproveTime(LocalDateTime.now());
        invocation.setApproveRemark(remark);
        return invocationMapper.updateById(invocation) > 0;
    }

    /**
     * 当前账号有权处理的智能体ID范围
     *
     * @return 可使用的智能体ID；超管或无登录态的内部调用返回 null，表示不收窄
     */
    private Set<Long> visibleAgentIds() {
        AiUserContext context = AiUserContext.capture();
        if (context.superAdmin() || context.userId() == null) {
            return null;
        }
        return resourceGrantChecker.filterAccessible(ResourceGrantType.AGENT, invocationMapper.selectInvolvedAgentIds());
    }

    /**
     * 取出待处理的审批单，并确认当前账号有权处理
     * <p>
     * 校验全部放在改状态之前：无权处理的人不能让审批单发生任何状态变化。
     */
    private AiToolInvocation requireOperable(Long invocationId) {
        AiToolInvocation invocation = requirePending(invocationId);
        assertDataScope(invocationId);
        assertAgentAccess(invocation);
        return invocation;
    }

    /**
     * 校验审批单在当前账号的数据范围内
     * <p>
     * 列表按数据权限过滤，操作必须是同一口径：否则只有本部门范围的审批人虽然看不到别的部门的单子，
     * 却仍能拿着单号直接通过。
     */
    private void assertDataScope(Long invocationId) {
        if (invocationMapper.selectByIdInDataScope(invocationId) == null) {
            throw new ServiceException("该审批单不在你的数据权限范围内，无法处理");
        }
    }

    /**
     * 校验审批人有权使用该智能体
     * <p>
     * 审批通过即由审批人「代为执行」，等同于审批人在使用这个智能体。
     * 不属于任何智能体的调用没有授权可判，直接放行。
     */
    private void assertAgentAccess(AiToolInvocation invocation) {
        if (invocation.getAgentId() == null) {
            return;
        }
        resourceGrantChecker.assertAccess(ResourceGrantType.AGENT, invocation.getAgentId(), invocation.getAgentCode());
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

    /**
     * 回填申请人昵称
     * <p>
     * 名称由后端按当前页的申请人ID批量取，不经过系统接口的数据范围：
     * 审批人不必拥有查看申请人所在部门的权限。系统记录（申请人为空或 -1）与已删除用户取不到昵称，留空由页面兜底。
     */
    private void fillUserName(List<AiToolInvocationVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Set<Long> userIds = list.stream()
            .map(AiToolInvocationVo::getCreateBy)
            .filter(userId -> userId != null && userId > 0)
            .collect(Collectors.toSet());
        if (userIds.isEmpty()) {
            return;
        }
        Map<Long, String> names = userService.selectUserNicksByIds(userIds);
        list.forEach(vo -> {
            if (vo.getCreateBy() != null && vo.getCreateBy() > 0) {
                vo.setUserName(names.get(vo.getCreateBy()));
            }
        });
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

    /**
     * 校验审批人自身拥有该工具的使用权限
     * <p>
     * 否则只要拿到审批权限，就能借审批链路执行任意工具，绕过工具级授权。
     * 通过即代表「批准并代为执行」，审批人必须自己也有资格调用。
     */
    private void assertToolPermission(AiTool tool) {
        if (StringUtils.isBlank(tool.getPermission())) {
            return;
        }
        try {
            if (LoginHelper.isSuperAdmin() || StpUtil.hasPermission(tool.getPermission())) {
                return;
            }
        } catch (Exception e) {
            throw new ServiceException("无法校验工具权限：" + e.getMessage());
        }
        throw new ServiceException("你没有该工具的使用权限，无法审批执行：" + tool.getToolCode());
    }

    private Long currentUserId() {
        try {
            return LoginHelper.getUserId();
        } catch (Exception e) {
            return null;
        }
    }

}
