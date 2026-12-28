package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiResourceGrant;
import com.lucky.ai.domain.AiTool;
import com.lucky.ai.domain.AiToolInvocation;
import com.lucky.ai.domain.bo.AiToolInvocationBo;
import com.lucky.ai.domain.vo.AiToolInvocationVo;
import com.lucky.ai.enums.AiApprovalStatus;
import com.lucky.ai.enums.GrantSubjectType;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiResourceGrantMapper;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import com.lucky.ai.mapper.AiToolMapper;
import com.lucky.ai.agent.execute.ToolExecutorFactory;
import com.lucky.ai.context.AiUserContext;
import com.lucky.ai.grant.ResourceGrantChecker;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.system.api.UserService;
import dev.langchain4j.service.tool.ToolExecutor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 审批中心的授权边界
 * <p>
 * 审批通过等于审批人「代为执行」，所以审批人必须同时具备工具权限和智能体的使用授权，
 * 审批单还要在自己的数据权限范围内。这里用真实的 {@link ResourceGrantChecker} 走一遍授权匹配，
 * 锁三件事：没被授权的智能体既审批不了、也拒绝不了，列表里也看不到；范围外的单子同样不能审批。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiToolInvocationServiceImplTest {

    private static final Long USER_ID = 9L;
    private static final Long ROLE_ID = 3L;
    private static final Long OTHER_ROLE_ID = 1L;
    private static final Long AGENT_ID = 7L;
    private static final Long FREE_AGENT_ID = 8L;
    private static final Long INVOCATION_ID = 11L;

    @Mock
    private AiToolInvocationMapper invocationMapper;
    @Mock
    private AiToolMapper toolMapper;
    @Mock
    private ToolExecutorFactory toolExecutorFactory;
    @Mock
    private AiResourceGrantMapper grantMapper;
    @Mock
    private ToolExecutor executor;
    @Mock
    private UserService userService;

    private AiToolInvocationServiceImpl invocationService;

    private AiToolInvocationServiceImpl service() {
        if (invocationService == null) {
            invocationService = new AiToolInvocationServiceImpl(
                invocationMapper, toolMapper, toolExecutorFactory, new ResourceGrantChecker(grantMapper), userService);
        }
        return invocationService;
    }

    @AfterEach
    void tearDown() {
        AiUserContext.clear();
    }

    @Test
    @DisplayName("审批通过：审批人未获智能体授权时拒绝，审批单保持待处理且不触碰工具")
    void approveBlockedWithoutAgentGrant() {
        loginAs(USER_ID, ROLE_ID);
        AiToolInvocation invocation = givenPendingInvocation();
        // 智能体只授权给了别的角色
        when(grantMapper.selectEnabledByResourceIds(ResourceGrantType.AGENT, List.of(AGENT_ID)))
            .thenReturn(List.of(grant(AGENT_ID, GrantSubjectType.ROLE, OTHER_ROLE_ID)));

        assertThatThrownBy(() -> service().approve(INVOCATION_ID, "同意"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("权限");

        assertThat(invocation.getStatus()).isEqualTo(AiApprovalStatus.PENDING.getCode());
        verify(invocationMapper, never()).approveIfPending(any(), any(), any(), any());
        verify(invocationMapper, never()).finishExecution(any(), any(), any(), any());
        verifyNoInteractions(toolMapper, toolExecutorFactory);
    }

    @Test
    @DisplayName("审批拒绝：同样要求审批人持有智能体授权")
    void rejectBlockedWithoutAgentGrant() {
        loginAs(USER_ID, ROLE_ID);
        AiToolInvocation invocation = givenPendingInvocation();
        when(grantMapper.selectEnabledByResourceIds(ResourceGrantType.AGENT, List.of(AGENT_ID)))
            .thenReturn(List.of(grant(AGENT_ID, GrantSubjectType.ROLE, OTHER_ROLE_ID)));

        assertThatThrownBy(() -> service().reject(INVOCATION_ID, "不同意"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("权限");

        assertThat(invocation.getStatus()).isEqualTo(AiApprovalStatus.PENDING.getCode());
        verify(invocationMapper, never()).rejectIfPending(any(), any(), any(), any());
    }

    @Test
    @DisplayName("审批通过：审批人所在角色被授权时放行并执行工具")
    void approveAllowedWithAgentGrant() {
        loginAs(USER_ID, ROLE_ID);
        givenPendingInvocation();
        when(grantMapper.selectEnabledByResourceIds(ResourceGrantType.AGENT, List.of(AGENT_ID)))
            .thenReturn(List.of(grant(AGENT_ID, GrantSubjectType.ROLE, ROLE_ID)));
        AiTool tool = new AiTool();
        tool.setToolCode("refund_order");
        when(toolMapper.selectByToolCode("refund_order")).thenReturn(tool);
        when(toolExecutorFactory.create(tool)).thenReturn(executor);
        when(invocationMapper.approveIfPending(eq(INVOCATION_ID), nullable(Long.class), any(), eq("同意"))).thenReturn(1);
        when(executor.execute(any(), isNull())).thenReturn("{\"ok\":true}");

        assertThat(service().approve(INVOCATION_ID, "同意")).isTrue();

        verify(invocationMapper).approveIfPending(eq(INVOCATION_ID), nullable(Long.class), any(), eq("同意"));
        verify(invocationMapper).finishExecution(INVOCATION_ID, AiApprovalStatus.EXECUTED.getCode(), "{\"ok\":true}", null);
    }

    @Test
    @DisplayName("审批通过：并发通过时条件更新失败，不执行工具也不回写结果")
    void approveLosesCasDoesNotExecute() {
        loginAs(USER_ID, ROLE_ID);
        givenPendingInvocation();
        when(grantMapper.selectEnabledByResourceIds(ResourceGrantType.AGENT, List.of(AGENT_ID)))
            .thenReturn(List.of(grant(AGENT_ID, GrantSubjectType.ROLE, ROLE_ID)));
        AiTool tool = new AiTool();
        tool.setToolCode("refund_order");
        when(toolMapper.selectByToolCode("refund_order")).thenReturn(tool);
        when(toolExecutorFactory.create(tool)).thenReturn(executor);
        // 另一个审批人已经先把 pending 改成了 approved，本次条件更新影响行数为 0
        when(invocationMapper.approveIfPending(eq(INVOCATION_ID), nullable(Long.class), any(), anyString())).thenReturn(0);

        assertThatThrownBy(() -> service().approve(INVOCATION_ID, "同意"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("已被处理");

        verify(executor, never()).execute(any(), any());
        verify(invocationMapper, never()).finishExecution(any(), any(), any(), any());
    }

    @Test
    @DisplayName("审批通过：工具执行失败时回写 failed，审批人信息不回滚且执行不包在事务内")
    void approveExecutionFailurePersistsFailedWithoutTransaction() throws Exception {
        loginAs(USER_ID, ROLE_ID);
        givenPendingInvocation();
        when(grantMapper.selectEnabledByResourceIds(ResourceGrantType.AGENT, List.of(AGENT_ID)))
            .thenReturn(List.of(grant(AGENT_ID, GrantSubjectType.ROLE, ROLE_ID)));
        AiTool tool = new AiTool();
        tool.setToolCode("refund_order");
        when(toolMapper.selectByToolCode("refund_order")).thenReturn(tool);
        when(toolExecutorFactory.create(tool)).thenReturn(executor);
        when(invocationMapper.approveIfPending(eq(INVOCATION_ID), nullable(Long.class), any(), eq("同意"))).thenReturn(1);
        when(executor.execute(any(), isNull())).thenThrow(new IllegalStateException("下游接口超时"));

        assertThatThrownBy(() -> service().approve(INVOCATION_ID, "同意"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("下游接口超时");

        verify(executor, times(1)).execute(any(), isNull());
        // 执行失败只回写结果：审批通过的条件更新已落库，不会被回滚
        verify(invocationMapper).approveIfPending(eq(INVOCATION_ID), nullable(Long.class), any(), eq("同意"));
        verify(invocationMapper).finishExecution(INVOCATION_ID, AiApprovalStatus.FAILED.getCode(), null, "下游接口超时");
        Method approve = AiToolInvocationServiceImpl.class.getMethod("approve", Long.class, String.class);
        assertThat(approve.isAnnotationPresent(Transactional.class)).isFalse();
    }

    @Test
    @DisplayName("审批拒绝：条件更新抢占失败时拒绝，不覆盖已处理的审批单")
    void rejectLosesCas() {
        loginAs(USER_ID, ROLE_ID);
        givenPendingInvocation();
        when(grantMapper.selectEnabledByResourceIds(ResourceGrantType.AGENT, List.of(AGENT_ID)))
            .thenReturn(List.of(grant(AGENT_ID, GrantSubjectType.ROLE, ROLE_ID)));
        when(invocationMapper.rejectIfPending(eq(INVOCATION_ID), nullable(Long.class), any(), eq("不同意"))).thenReturn(0);

        assertThatThrownBy(() -> service().reject(INVOCATION_ID, "不同意"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("已被处理");
    }

    @Test
    @DisplayName("审批拒绝：条件更新命中时返回成功并记录审批意见")
    void rejectUsesConditionalUpdate() {
        loginAs(USER_ID, ROLE_ID);
        givenPendingInvocation();
        when(grantMapper.selectEnabledByResourceIds(ResourceGrantType.AGENT, List.of(AGENT_ID)))
            .thenReturn(List.of(grant(AGENT_ID, GrantSubjectType.ROLE, ROLE_ID)));
        when(invocationMapper.rejectIfPending(eq(INVOCATION_ID), nullable(Long.class), any(), eq("不同意"))).thenReturn(1);

        assertThat(service().reject(INVOCATION_ID, "不同意")).isTrue();

        verify(invocationMapper).rejectIfPending(eq(INVOCATION_ID), nullable(Long.class), any(), eq("不同意"));
        verify(invocationMapper, never()).updateById(any(AiToolInvocation.class));
    }

    @Test
    @DisplayName("列表：只保留有权使用的智能体的审批单，未配置授权的智能体视为不限制")
    void listScopedToAccessibleAgents() {
        loginAs(USER_ID, ROLE_ID);
        // 用 LinkedHashSet 固定顺序：授权判定按入参顺序批量查库，顺序不定会让桩对不上
        when(invocationMapper.selectInvolvedAgentIds()).thenReturn(new LinkedHashSet<>(List.of(AGENT_ID, FREE_AGENT_ID)));
        when(grantMapper.selectEnabledByResourceIds(ResourceGrantType.AGENT, List.of(AGENT_ID, FREE_AGENT_ID)))
            .thenReturn(List.of(grant(AGENT_ID, GrantSubjectType.ROLE, OTHER_ROLE_ID)));
        when(invocationMapper.selectPageInvocationList(any(), any(), any())).thenReturn(new Page<>());

        service().queryPage(new AiToolInvocationBo(), new PageQuery(10, 1));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Set<Long>> visible = ArgumentCaptor.forClass(Set.class);
        verify(invocationMapper).selectPageInvocationList(any(), any(), visible.capture());
        assertThat(visible.getValue()).containsExactly(FREE_AGENT_ID);
    }

    @Test
    @DisplayName("列表：当前账号没有任何可用的智能体时直接返回空页，不再查列表")
    void listEmptyWhenNoAccessibleAgent() {
        loginAs(USER_ID, ROLE_ID);
        when(invocationMapper.selectInvolvedAgentIds()).thenReturn(Set.of(AGENT_ID));
        when(grantMapper.selectEnabledByResourceIds(ResourceGrantType.AGENT, List.of(AGENT_ID)))
            .thenReturn(List.of(grant(AGENT_ID, GrantSubjectType.ROLE, OTHER_ROLE_ID)));

        assertThat(service().queryPage(new AiToolInvocationBo(), new PageQuery(10, 1)).getTotal()).isZero();

        verify(invocationMapper, never()).selectPageInvocationList(any(), any(), any());
    }

    @Test
    @DisplayName("列表：超管不按智能体收窄")
    void listNotScopedForSuperAdmin() {
        loginAs(SystemConstants.SUPER_ADMIN_USER_ID, ROLE_ID);
        when(invocationMapper.selectPageInvocationList(any(), any(), isNull())).thenReturn(new Page<>());

        service().queryPage(new AiToolInvocationBo(), new PageQuery(10, 1));

        verify(invocationMapper, never()).selectInvolvedAgentIds();
        verifyNoInteractions(grantMapper);
    }

    @Test
    @DisplayName("审批通过：审批单不在数据权限范围内时拒绝，审批单保持待处理且不触碰工具")
    void approveBlockedOutsideDataScope() {
        loginAs(USER_ID, ROLE_ID);
        AiToolInvocation invocation = givenPendingInvocation();
        // 数据权限按申请人的部门、创建者过滤，范围外的单子查不到
        when(invocationMapper.selectByIdInDataScope(INVOCATION_ID)).thenReturn(null);

        assertThatThrownBy(() -> service().approve(INVOCATION_ID, "同意"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("数据权限范围内");

        assertThat(invocation.getStatus()).isEqualTo(AiApprovalStatus.PENDING.getCode());
        verify(invocationMapper, never()).updateById(any(AiToolInvocation.class));
        verifyNoInteractions(toolMapper, toolExecutorFactory, grantMapper);
    }

    @Test
    @DisplayName("审批拒绝：同样要求审批单在数据权限范围内")
    void rejectBlockedOutsideDataScope() {
        loginAs(USER_ID, ROLE_ID);
        AiToolInvocation invocation = givenPendingInvocation();
        when(invocationMapper.selectByIdInDataScope(INVOCATION_ID)).thenReturn(null);

        assertThatThrownBy(() -> service().reject(INVOCATION_ID, "不同意"))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("数据权限范围内");

        assertThat(invocation.getStatus()).isEqualTo(AiApprovalStatus.PENDING.getCode());
        verify(invocationMapper, never()).updateById(any(AiToolInvocation.class));
        verifyNoInteractions(grantMapper);
    }

    @Test
    @DisplayName("列表：申请人昵称由后端按ID回填，系统记录与已删除用户留空")
    void fillsUserNameForList() {
        loginAs(SystemConstants.SUPER_ADMIN_USER_ID, ROLE_ID);
        Page<AiToolInvocationVo> page = new Page<>();
        page.setRecords(List.of(
            invocationOf(9L, 3L),
            // 自动填充的无用户标记，不应拿去查昵称
            invocationOf(-1L, 3L),
            invocationOf(404L, 5L)));
        when(invocationMapper.selectPageInvocationList(any(), any(), isNull())).thenReturn(page);
        when(userService.selectUserNicksByIds(Set.of(9L, 404L))).thenReturn(Map.of(9L, "测试用户"));

        List<AiToolInvocationVo> rows = service().queryPage(new AiToolInvocationBo(), new PageQuery(10, 1))
            .getRows().stream().toList();

        assertThat(rows).extracting(AiToolInvocationVo::getUserName).containsExactly("测试用户", null, null);
    }

    @Test
    @DisplayName("启动回收：审批通过后长时间未回写的记录置为执行失败")
    void recoversStaleApprovedInvocations() {
        AiToolInvocation first = pendingInvocation();
        AiToolInvocation second = pendingInvocation();
        second.setInvocationId(12L);
        when(invocationMapper.selectStaleApproved(any())).thenReturn(List.of(first, second));
        when(invocationMapper.finishExecution(eq(INVOCATION_ID), eq(AiApprovalStatus.FAILED.getCode()), isNull(), anyString()))
            .thenReturn(1);
        when(invocationMapper.finishExecution(eq(12L), eq(AiApprovalStatus.FAILED.getCode()), isNull(), anyString()))
            .thenReturn(0);

        assertThat(service().recoverStaleApproved()).isEqualTo(1);

        verify(invocationMapper).finishExecution(eq(INVOCATION_ID), eq(AiApprovalStatus.FAILED.getCode()), isNull(), anyString());
        verify(invocationMapper).finishExecution(eq(12L), eq(AiApprovalStatus.FAILED.getCode()), isNull(), anyString());
    }

    @Test
    @DisplayName("启动回收：没有残留记录时不写库")
    void skipsRecoveryWhenNoStaleApproved() {
        when(invocationMapper.selectStaleApproved(any())).thenReturn(List.of());

        assertThat(service().recoverStaleApproved()).isZero();

        verify(invocationMapper, never()).finishExecution(any(), any(), any(), any());
    }

    @Test
    @DisplayName("审批通过：执行结果回写未命中时仍按成功返回，但保留回写结果可排查")
    void approveSucceedsEvenWhenResultWriteMisses() {
        loginAs(USER_ID, ROLE_ID);
        givenPendingInvocation();
        when(grantMapper.selectEnabledByResourceIds(ResourceGrantType.AGENT, List.of(AGENT_ID)))
            .thenReturn(List.of(grant(AGENT_ID, GrantSubjectType.ROLE, ROLE_ID)));
        AiTool tool = new AiTool();
        tool.setToolCode("refund_order");
        when(toolMapper.selectByToolCode("refund_order")).thenReturn(tool);
        when(toolExecutorFactory.create(tool)).thenReturn(executor);
        when(invocationMapper.approveIfPending(eq(INVOCATION_ID), nullable(Long.class), any(), eq("同意"))).thenReturn(1);
        when(executor.execute(any(), isNull())).thenReturn("{\"ok\":true}");
        when(invocationMapper.finishExecution(eq(INVOCATION_ID), anyString(), anyString(), isNull())).thenReturn(0);

        assertThat(service().approve(INVOCATION_ID, "同意")).isTrue();

        verify(invocationMapper).finishExecution(INVOCATION_ID, AiApprovalStatus.EXECUTED.getCode(), "{\"ok\":true}", null);
    }

    private AiToolInvocationVo invocationOf(Long createBy, Long createDept) {
        AiToolInvocationVo vo = new AiToolInvocationVo();
        vo.setCreateBy(createBy);
        vo.setCreateDept(createDept);
        return vo;
    }

    private void loginAs(Long userId, Long roleId) {
        AiUserContext.set(new AiUserContext(userId, 3L, SystemConstants.SUPER_ADMIN_USER_ID.equals(userId),
            Set.of(), Set.of(roleId)));
    }

    /**
     * 桩好一张待审批单并返回同一个实例，便于断言审批被拒后它的状态没有变化
     */
    private AiToolInvocation givenPendingInvocation() {
        AiToolInvocation invocation = pendingInvocation();
        when(invocationMapper.selectById(INVOCATION_ID)).thenReturn(invocation);
        // 默认在数据权限范围内，专门测数据范围的用例会另行覆盖
        when(invocationMapper.selectByIdInDataScope(INVOCATION_ID)).thenReturn(invocation);
        return invocation;
    }

    private AiToolInvocation pendingInvocation() {
        AiToolInvocation invocation = new AiToolInvocation();
        invocation.setInvocationId(INVOCATION_ID);
        invocation.setAgentId(AGENT_ID);
        invocation.setAgentCode("order-assistant");
        invocation.setToolCode("refund_order");
        invocation.setArguments("{\"orderId\":\"A1001\"}");
        invocation.setStatus(AiApprovalStatus.PENDING.getCode());
        return invocation;
    }

    private AiResourceGrant grant(Long resourceId, GrantSubjectType subjectType, Long subjectId) {
        AiResourceGrant grant = new AiResourceGrant();
        grant.setResourceType(ResourceGrantType.AGENT.getCode());
        grant.setResourceId(resourceId);
        grant.setSubjectType(subjectType.getCode());
        grant.setSubjectId(subjectId);
        grant.setStatus(SystemConstants.NORMAL);
        return grant;
    }

}
