package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import cn.dev33.satoken.stp.StpUtil;
import com.lucky.ai.agent.execute.ToolExecutorFactory;
import com.lucky.common.agent.constant.ToolResultLimits;
import com.lucky.ai.domain.AiTool;
import com.lucky.ai.domain.AiToolInvocation;
import com.lucky.ai.domain.bo.AiToolInvocationBo;
import com.lucky.ai.domain.vo.AiToolInvocationVo;
import com.lucky.ai.enums.AiApprovalStatus;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import com.lucky.ai.mapper.AiToolMapper;
import com.lucky.ai.service.IAiToolInvocationService;
import com.lucky.ai.support.AuditFields;
import com.lucky.ai.support.RowFillers;
import com.lucky.common.core.utils.cache.TtlLruCache;
import com.lucky.ai.context.AiUserContext;
import com.lucky.ai.grant.ResourceGrantChecker;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.satoken.utils.LoginHelper;
import com.lucky.system.api.UserService;
import com.lucky.ai.config.ConditionalOnAiEnabled;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.service.tool.ToolExecutor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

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
@ConditionalOnAiEnabled
@Service
public class AiToolInvocationServiceImpl implements IAiToolInvocationService {

    /**
     * 回收残留「已通过」记录的宽限时间（分钟）
     * <p>
     * 多实例部署时其它节点可能正在执行审批单，只有超过该时长仍未回写结果才判定为执行中断。
     */
    private static final long STALE_APPROVED_MINUTES = 10;

    /**
     * 回收残留记录时写入的原因
     */
    private static final String STALE_APPROVED_MSG = "执行已中断（进程重启或任务丢失），系统已自动回收，请重新发起";

    /**
     * 涉及智能体的ID集合缓存有效期（毫秒）：列表按智能体授权收窄时高频使用，
     * 仅用于可见范围收敛，短 TTL 缓存兼顾查询开销与新增审批单的可见延迟
     */
    private static final long INVOLVED_AGENTS_CACHE_TTL_MILLIS = 30_000L;

    private static final String INVOLVED_AGENTS_CACHE_KEY = "involved";

    /**
     * 参与过审批的智能体ID缓存，避免每次列表请求都对调用记录表分组扫描
     */
    private final TtlLruCache<String, Set<Long>> involvedAgentIdsCache =
        new TtlLruCache<>(1, INVOLVED_AGENTS_CACHE_TTL_MILLIS);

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
    public Boolean approve(Long invocationId, String remark) {
        AiToolInvocation invocation = requireOperable(invocationId);

        AiTool tool = toolMapper.selectByToolCode(invocation.getToolCode());
        if (tool == null) {
            throw new ServiceException("工具已不存在：" + invocation.getToolCode());
        }
        // 先校验再改状态：校验失败时审批单应保持待处理，而不是留下「已通过未执行」的脏状态
        assertToolPermission(tool);
        ToolExecutor executor = toolExecutorFactory.create(tool);
        if (executor == null) {
            throw new ServiceException("工具接入方式无法识别：" + tool.getToolType());
        }
        // 条件更新抢占审批单：并发通过时只有一个请求能把 pending 改为 approved，其余请求直接拒绝
        if (!markApproved(invocationId, remark)) {
            throw new ServiceException("该审批单已被处理，无法重复审批");
        }

        // 外部工具执行不包在数据库事务里：执行失败只回写结果，不回滚审批人、审批时间与已通过状态
        try {
            ToolExecutionRequest request = ToolExecutionRequest.builder()
                .name(tool.getToolCode())
                .arguments(StringUtils.isBlank(invocation.getArguments()) ? "{}" : invocation.getArguments())
                .build();
            String result = executor.execute(request, null);
            markResult(invocationId, AiApprovalStatus.EXECUTED, result, null);
            log.info("审批通过并执行完成 invocationId={} tool={}", invocationId, tool.getToolCode());
            return true;
        } catch (Exception e) {
            log.error("审批通过后执行失败 invocationId={}", invocationId, e);
            markResult(invocationId, AiApprovalStatus.FAILED, null, e.getMessage());
            throw new ServiceException("工具执行失败：" + e.getMessage());
        }
    }

    @Override
    public Boolean reject(Long invocationId, String remark) {
        requireOperable(invocationId);
        // 与审批通过同一套 CAS：只有仍为待审批的单子才能被拒绝
        if (invocationMapper.rejectIfPending(invocationId, AiUserContext.capture().userId(), LocalDateTime.now(), remark) == 0) {
            throw new ServiceException("该审批单已被处理，无法重复审批");
        }
        return true;
    }

    @Override
    public int recoverStaleApproved() {
        LocalDateTime before = LocalDateTime.now().minusMinutes(STALE_APPROVED_MINUTES);
        List<AiToolInvocation> stale = invocationMapper.selectStaleApproved(before);
        if (stale.isEmpty()) {
            return 0;
        }
        int recovered = 0;
        for (AiToolInvocation invocation : stale) {
            int rows = invocationMapper.finishExecution(invocation.getInvocationId(),
                AiApprovalStatus.FAILED.getCode(), null, STALE_APPROVED_MSG);
            if (rows > 0) {
                recovered++;
            }
        }
        if (recovered > 0) {
            log.warn("回收审批通过后长时间未执行的工具调用记录 {} 个", recovered);
        }
        return recovered;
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
        Set<Long> involved = involvedAgentIdsCache.getOrLoad(INVOLVED_AGENTS_CACHE_KEY,
            invocationMapper::selectInvolvedAgentIds);
        return resourceGrantChecker.filterAccessible(ResourceGrantType.AGENT, involved == null ? Set.of() : involved);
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
        RowFillers.fillUserNicknames(userService, list, AiToolInvocationVo::getCreateBy,
            AiToolInvocationVo::setUserName);
    }

    /**
     * 把审批单从待审批改为已通过
     *
     * @return true 表示本次抢占成功，false 表示审批单已被并发处理
     */
    private boolean markApproved(Long invocationId, String remark) {
        return invocationMapper.approveIfPending(invocationId, AiUserContext.capture().userId(), LocalDateTime.now(), remark) > 0;
    }

    /**
     * 回写审批后执行结果
     */
    private void markResult(Long invocationId, AiApprovalStatus status, String result, String errorMsg) {
        String trimmed = AuditFields.truncate(result, ToolResultLimits.RECORD_MAX_LENGTH, "...");
        int rows = invocationMapper.finishExecution(invocationId, status.getCode(), trimmed, errorMsg);
        if (rows == 0) {
            // 回写只命中「已通过」中间态：影响行数为 0 说明状态已被并发改动或记录已不存在，结果没有落库，必须留痕
            log.warn("工具执行结果回写未命中，审批单状态可能已变化 invocationId={} status={}",
                invocationId, status.getCode());
        }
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

}
