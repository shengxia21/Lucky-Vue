package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiQuota;
import com.lucky.ai.domain.bo.AiQuotaBo;
import com.lucky.ai.domain.vo.AiQuotaVo;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.annotation.DataColumn;
import com.lucky.common.mybatis.annotation.DataPermission;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 配额数据层
 *
 * @author lucky
 */
public interface AiQuotaMapper extends BaseMapperPlus<AiQuota, AiQuotaVo> {

    /**
     * 配额主体的部门维度条件
     * <p>
     * 配额没有独立的 dept_id / user_id 列，部门与用户主体统一落在 {@code subject_type + subject_id} 上，
     * 因此把主体ID按类型映射成数据权限要比较的值：部门主体直接取 {@code subject_id}，
     * 用户主体借助 {@code sys_user} 换算出所属部门，这样「部门及以下」范围的角色也能看到成员的个人配额。
     * 全局主体不属于任何部门，通过 ELSE 0 落到范围之外，只对「全部数据权限」角色可见。
     */
    String DEPT_SUBJECT_SCOPE = "(CASE WHEN subject_type = 'dept' THEN subject_id "
        + "WHEN subject_type = 'user' THEN (SELECT u.dept_id FROM sys_user u WHERE u.user_id = ai_quota.subject_id) "
        + "ELSE 0 END)";

    /**
     * 配额主体的用户维度条件
     * <p>
     * 仅用户主体参与「仅本人」比较，部门与全局主体的 {@code subject_id} 是部门ID与 0，不能与用户ID比较。
     */
    String USER_SUBJECT_SCOPE = "(CASE WHEN subject_type = 'user' THEN subject_id ELSE 0 END)";

    /**
     * 分页查询配额列表
     * <p>
     * 按角色数据范围过滤：部门维度看主体的所属部门，仅本人看主体是否当前用户。
     * 没有经过数据范围授权的部门、用户配额不会出现在列表里，与系统模块用户列表口径一致。
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return 配额分页数据
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = DEPT_SUBJECT_SCOPE),
        @DataColumn(key = "userName", value = USER_SUBJECT_SCOPE)
    })
    default Page<AiQuotaVo> selectPageQuotaList(Page<AiQuota> page, AiQuotaBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiQuota.class)
            .eqIfText(AiQuota::getSubjectType, bo.getSubjectType())
            .eqIfPresent(AiQuota::getSubjectId, bo.getSubjectId())
            .eqIfText(AiQuota::getPeriod, bo.getPeriod())
            .eqIfText(AiQuota::getStatus, bo.getStatus())
            // 主体名称不在配额表上，按主体类型回查部门名或用户昵称/账号；整体加括号，避免 OR 与其它条件混淆
            .apply(StringUtils.isNotBlank(bo.getSubjectName()),
                "((subject_type = 'dept' AND subject_id IN (SELECT dept_id FROM sys_dept WHERE dept_name LIKE {0})) "
                    + "OR (subject_type = 'user' AND subject_id IN "
                    + "(SELECT user_id FROM sys_user WHERE nick_name LIKE {0} OR user_name LIKE {0})))",
                "%" + bo.getSubjectName() + "%")
            .orderByAsc(AiQuota::getSubjectType)
            .build());
    }

    /**
     * 查询某主体下启用中的配额，一个主体在单个周期内最多一条
     *
     * @param subjectType 主体类型（global/dept/user）
     * @param subjectId   主体ID，全局传0
     * @return 配额列表，未配置时返回空集合
     */
    default List<AiQuota> selectEnabledBySubject(String subjectType, Long subjectId) {
        return this.selectList(QueryBuilder.lambda(AiQuota.class)
            .eq(AiQuota::getSubjectType, subjectType)
            .eq(AiQuota::getSubjectId, subjectId)
            .eq(AiQuota::getStatus, SystemConstants.NORMAL)
            .build());
    }

    /**
     * 原子累加用量
     * <p>
     * 用 SQL 自增而不是「查出来加完再写回」，避免并发调用时丢更新。
     *
     * @param quotaId 配额ID
     * @param tokens  本次消耗的 Token 数
     * @param cost    本次消耗的金额（元）
     * @return 影响行数
     */
    default int accumulate(Long quotaId, long tokens, BigDecimal cost) {
        return this.lambda()
            .eq(AiQuota::getQuotaId, quotaId)
            .setIncrBy(AiQuota::getUsedTokens, tokens)
            .setIncrBy(AiQuota::getUsedCost, cost)
            .set(AiQuota::getUpdateTime, LocalDateTime.now())
            .updateCount();
    }

    /**
     * 清零已用量并推后重置时间
     *
     * @param quotaId   配额ID
     * @param resetTime 下次重置时间
     * @return 影响行数
     */
    default int reset(Long quotaId, LocalDateTime resetTime) {
        return this.lambda()
            .eq(AiQuota::getQuotaId, quotaId)
            .set(AiQuota::getUsedTokens, 0L)
            .set(AiQuota::getUsedCost, BigDecimal.ZERO)
            .set(AiQuota::getResetTime, resetTime)
            .set(AiQuota::getUpdateTime, LocalDateTime.now())
            .updateCount();
    }

}
