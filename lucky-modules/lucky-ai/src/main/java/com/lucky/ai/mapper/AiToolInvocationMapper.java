package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiToolInvocation;
import com.lucky.ai.domain.bo.AiToolInvocationBo;
import com.lucky.ai.domain.vo.AiToolInvocationVo;
import com.lucky.ai.enums.AiApprovalStatus;
import com.lucky.common.mybatis.annotation.DataColumn;
import com.lucky.common.mybatis.annotation.DataPermission;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AI 工具调用记录数据层
 *
 * @author lucky
 */
public interface AiToolInvocationMapper extends BaseMapperPlus<AiToolInvocation, AiToolInvocationVo> {

    /**
     * 分页查询工具调用记录，兼作审批单列表
     * <p>
     * 按角色数据范围过滤：部门维度看申请人的 {@code create_dept}，仅本人看 {@code create_by}，
     * 与系统模块用户列表的口径一致。与智能体授权是两条并行的线，同时生效。
     * 没有申请人的系统记录（自动填充为 -1）对非全量范围的角色不可见。
     *
     * @param page            分页参数
     * @param bo              查询条件
     * @param visibleAgentIds 当前账号有权使用的智能体ID，为 null 表示不按智能体收窄
     * @return 调用记录分页数据
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = "create_dept"),
        @DataColumn(key = "userName", value = "create_by")
    })
    default Page<AiToolInvocationVo> selectPageInvocationList(Page<AiToolInvocation> page, AiToolInvocationBo bo,
                                                              Set<Long> visibleAgentIds) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiToolInvocation.class)
            .eqIfPresent(AiToolInvocation::getAgentId, bo.getAgentId())
            .eqIfPresent(AiToolInvocation::getCreateBy, bo.getCreateBy())
            .eqIfPresent(AiToolInvocation::getCreateDept, bo.getCreateDept())
            .eqIfText(AiToolInvocation::getToolCode, bo.getToolCode())
            .eqIfText(AiToolInvocation::getStatus, bo.getStatus())
            .eqIfText(AiToolInvocation::getTraceId, bo.getTraceId())
            .eqIfText(AiToolInvocation::getRiskLevel, bo.getRiskLevel())
            .betweenParams(AiToolInvocation::getCreateTime, bo.getParams(), "beginTime", "endTime")
            // 不属于任何智能体的调用没有授权可判，按不限制处理；其余只保留有权使用的智能体的记录
            .and(visibleAgentIds != null, wrapper -> wrapper
                .isNull(AiToolInvocation::getAgentId)
                .or()
                .in(AiToolInvocation::getAgentId, visibleAgentIds))
            .orderByDesc(AiToolInvocation::getCreateTime)
            .build());
    }

    /**
     * 按当前账号的数据权限读取审批单，范围外的记录查不到
     * <p>
     * 列表按数据权限过滤后，审批操作必须用同一口径校验：
     * 否则只有本部门范围的审批人虽然看不到其他部门的审批单，却仍能拿着单号直接通过。
     *
     * @param invocationId 调用ID
     * @return 数据范围内的审批单，范围外或不存在时为空
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = "create_dept"),
        @DataColumn(key = "userName", value = "create_by")
    })
    default AiToolInvocation selectByIdInDataScope(Long invocationId) {
        return this.selectById(invocationId);
    }

    /**
     * 按状态统计时间范围内的工具调用与审批单
     *
     * @param begin 起始时间（含）
     * @param end   结束时间（含）
     * @return 状态与数量
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = "create_dept"),
        @DataColumn(key = "userName", value = "create_by")
    })
    default List<Map<String, Object>> selectStatusDistribution(LocalDateTime begin, LocalDateTime end) {
        return this.selectMaps(QueryBuilder.lambda(AiToolInvocation.class)
            .select(AiToolInvocation::getStatus)
            .selectCountAll("total")
            .between(AiToolInvocation::getCreateTime, begin, end)
            .groupBy(AiToolInvocation::getStatus)
            .build());
    }

    /**
     * 统计当前数据范围内待审批的审批单数量
     *
     * @return 待审批数量
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = "create_dept"),
        @DataColumn(key = "userName", value = "create_by")
    })
    default long selectPendingCount() {
        return this.selectCount(QueryBuilder.lambda(AiToolInvocation.class)
            .eq(AiToolInvocation::getStatus, AiApprovalStatus.PENDING.getCode())
            .build());
    }

    /**
     * 审批通过：仅当审批单仍为待审批时改为已通过
     * <p>
     * 用条件更新做状态 CAS，避免两个审批人并发通过时同一高风险工具被执行两次。
     * 影响行数为 0 说明审批单已被处理，调用方不得再执行工具。
     *
     * @param invocationId 调用ID
     * @param approverId   审批人ID
     * @param approveTime  审批时间
     * @param remark       审批意见
     * @return 影响行数，1 表示本次抢占成功
     */
    default int approveIfPending(Long invocationId, Long approverId, LocalDateTime approveTime, String remark) {
        return this.update(null, Wrappers.<AiToolInvocation>lambdaUpdate()
            .set(AiToolInvocation::getStatus, AiApprovalStatus.APPROVED.getCode())
            .set(AiToolInvocation::getApproverId, approverId)
            .set(AiToolInvocation::getApproveTime, approveTime)
            .set(AiToolInvocation::getApproveRemark, remark)
            .eq(AiToolInvocation::getInvocationId, invocationId)
            .eq(AiToolInvocation::getStatus, AiApprovalStatus.PENDING.getCode()));
    }

    /**
     * 审批拒绝：仅当审批单仍为待审批时改为已拒绝
     * <p>
     * 与审批通过同一套 CAS 口径，避免「已通过」的单子被并发提交的拒绝覆盖。
     *
     * @param invocationId 调用ID
     * @param approverId   审批人ID
     * @param approveTime  审批时间
     * @param remark       审批意见
     * @return 影响行数，1 表示本次抢占成功
     */
    default int rejectIfPending(Long invocationId, Long approverId, LocalDateTime approveTime, String remark) {
        return this.update(null, Wrappers.<AiToolInvocation>lambdaUpdate()
            .set(AiToolInvocation::getStatus, AiApprovalStatus.REJECTED.getCode())
            .set(AiToolInvocation::getApproverId, approverId)
            .set(AiToolInvocation::getApproveTime, approveTime)
            .set(AiToolInvocation::getApproveRemark, remark)
            .eq(AiToolInvocation::getInvocationId, invocationId)
            .eq(AiToolInvocation::getStatus, AiApprovalStatus.PENDING.getCode()));
    }

    /**
     * 回写审批后执行结果
     * <p>
     * 只更新处于「已通过」中间态的记录，避免覆盖并发写入的终态。
     *
     * @param invocationId 调用ID
     * @param status       执行结果状态（executed / failed）
     * @param result       执行结果，可为空
     * @param errorMsg     失败原因，可为空
     * @return 影响行数，1 表示回写成功
     */
    default int finishExecution(Long invocationId, String status, String result, String errorMsg) {
        return this.update(null, Wrappers.<AiToolInvocation>lambdaUpdate()
            .set(AiToolInvocation::getStatus, status)
            .set(AiToolInvocation::getResult, result)
            .set(AiToolInvocation::getErrorMsg, errorMsg)
            .eq(AiToolInvocation::getInvocationId, invocationId)
            .eq(AiToolInvocation::getStatus, AiApprovalStatus.APPROVED.getCode()));
    }

    /**
     * 查询审批通过后超过指定时间仍未回写执行结果的调用记录
     *
     * @param before 审批时间早于该时刻的记录视为长时间未执行
     * @return 待回收的记录
     */
    default List<AiToolInvocation> selectStaleApproved(LocalDateTime before) {
        return this.selectList(QueryBuilder.lambda(AiToolInvocation.class)
            .eq(AiToolInvocation::getStatus, AiApprovalStatus.APPROVED.getCode())
            .lt(AiToolInvocation::getApproveTime, before)
            .build());
    }

    /**
     * 查询调用记录里出现过的智能体ID，供审批中心按智能体授权收窄列表
     * <p>
     * 以调用记录而不是智能体表为准：已删除智能体的历史审批单同样留在表里，
     * 用智能体表会漏掉这部分，导致这些记录对非超管完全不可见。
     *
     * @return 智能体ID集合，已去重且不含空值
     */
    default Set<Long> selectInvolvedAgentIds() {
        return this.selectObjs(QueryBuilder.lambda(AiToolInvocation.class)
                .select(AiToolInvocation::getAgentId)
                .groupBy(AiToolInvocation::getAgentId)
                .build())
            .stream()
            .filter(Objects::nonNull)
            .map(value -> ((Number) value).longValue())
            .collect(Collectors.toSet());
    }

}
