package com.lucky.ai.mapper;

import com.lucky.ai.domain.AiQuota;
import com.lucky.ai.domain.bo.AiQuotaBo;
import com.lucky.ai.domain.vo.AiQuotaVo;
import com.lucky.ai.enums.QuotaSubjectType;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.annotation.DataColumn;
import com.lucky.common.mybatis.annotation.DataPermission;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.LambdaQueryBuilder;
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
     * 部门主体类型码，取值与 {@link QuotaSubjectType#DEPT} 一致
     * <p>
     * 注解参数要求编译期常量，不能直接引用枚举的 {@code getCode()}，这里保留字面量并由单测锁住与枚举的一致性。
     */
    String SUBJECT_TYPE_DEPT = "dept";

    /**
     * 用户主体类型码，取值与 {@link QuotaSubjectType#USER} 一致
     */
    String SUBJECT_TYPE_USER = "user";

    /**
     * 配额主体的部门维度条件
     * <p>
     * 配额没有独立的 dept_id / user_id 列，部门与用户主体统一落在 {@code subject_type + subject_id} 上，
     * 因此把主体ID按类型映射成数据权限要比较的值：部门主体直接取 {@code subject_id}，
     * 用户主体借助 {@code sys_user} 换算出所属部门，这样「部门及以下」范围的角色也能看到成员的个人配额。
     * 全局主体不参与本条件，由 {@link #selectGlobalQuotaList} 单独放行。
     */
    String DEPT_SUBJECT_SCOPE = "(CASE WHEN subject_type = '" + SUBJECT_TYPE_DEPT + "' THEN subject_id "
        + "WHEN subject_type = '" + SUBJECT_TYPE_USER + "' THEN (SELECT u.dept_id FROM sys_user u WHERE u.user_id = ai_quota.subject_id) "
        + "ELSE 0 END)";

    /**
     * 配额主体的用户维度条件
     * <p>
     * 仅用户主体参与「仅本人」比较，部门与全局主体的 {@code subject_id} 是部门ID与 0，不能与用户ID比较。
     */
    String USER_SUBJECT_SCOPE = "(CASE WHEN subject_type = '" + SUBJECT_TYPE_USER
        + "' THEN subject_id ELSE 0 END)";

    /**
     * 查询全局配额
     * <p>
     * 全局配额约束所有 AI 调用，但不属于任何部门，不能按主体所属部门做数据范围过滤，
     * 否则普通用户连自己受哪条全局额度约束都看不到。全局行数量很少（每个周期最多一条），
     * 不分页，由调用方与数据范围内的部门/用户配额合并。
     *
     * @param bo 查询条件
     * @return 匹配条件的全局配额
     */
    default List<AiQuotaVo> selectGlobalQuotaList(AiQuotaBo bo) {
        return this.selectVoList(buildQuotaQuery(bo)
            .eq(AiQuota::getSubjectType, QuotaSubjectType.GLOBAL.getCode())
            .orderByAsc(AiQuota::getQuotaId)
            .build());
    }

    /**
     * 分页查询数据范围内的部门/用户配额
     * <p>
     * 全局主体由 {@link #selectGlobalQuotaList} 单独查询，这里固定排除，避免重复。
     * 用 LIMIT 而不是分页插件：全局行排在列表最前，部门/用户行的起始位置随全局行数偏移，
     * 不一定是页大小的整数倍，无法用 current/size 表达。
     *
     * @param bo     查询条件
     * @param offset 起始行号
     * @param limit  本次取多少行
     * @return 当前页的部门/用户配额
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = DEPT_SUBJECT_SCOPE),
        @DataColumn(key = "userName", value = USER_SUBJECT_SCOPE)
    })
    default List<AiQuotaVo> selectScopedQuotaList(AiQuotaBo bo, long offset, long limit) {
        return this.selectVoList(buildQuotaQuery(bo)
            .ne(AiQuota::getSubjectType, QuotaSubjectType.GLOBAL.getCode())
            .orderByAsc(AiQuota::getSubjectType)
            .orderByAsc(AiQuota::getQuotaId)
            .last("LIMIT " + offset + ", " + limit)
            .build());
    }

    /**
     * 统计数据范围内的部门/用户配额总数
     * <p>
     * 条件与 {@link #selectScopedQuotaList} 保持一致，否则总数与列表会对不上。
     *
     * @param bo 查询条件
     * @return 部门/用户配额总数
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = DEPT_SUBJECT_SCOPE),
        @DataColumn(key = "userName", value = USER_SUBJECT_SCOPE)
    })
    default long countScopedQuotaList(AiQuotaBo bo) {
        return this.selectCount(buildQuotaQuery(bo)
            .ne(AiQuota::getSubjectType, QuotaSubjectType.GLOBAL.getCode())
            .build());
    }

    /**
     * 列表筛选条件，全局与部门/用户两条查询共用，避免两边条件写歪
     */
    private LambdaQueryBuilder<AiQuota> buildQuotaQuery(AiQuotaBo bo) {
        return QueryBuilder.lambda(AiQuota.class)
            .eqIfText(AiQuota::getSubjectType, bo.getSubjectType())
            .eqIfPresent(AiQuota::getSubjectId, bo.getSubjectId())
            .eqIfText(AiQuota::getPeriod, bo.getPeriod())
            .eqIfText(AiQuota::getStatus, bo.getStatus())
            // 主体名称不在配额表上，按主体类型回查部门名或用户昵称/账号；整体加括号，避免 OR 与其它条件混淆
            .apply(StringUtils.isNotBlank(bo.getSubjectName()),
                "((subject_type = '" + SUBJECT_TYPE_DEPT + "' AND subject_id IN (SELECT dept_id FROM sys_dept WHERE dept_name LIKE {0})) "
                    + "OR (subject_type = '" + SUBJECT_TYPE_USER + "' AND subject_id IN "
                    + "(SELECT user_id FROM sys_user WHERE nick_name LIKE {0} OR user_name LIKE {0})))",
                "%" + bo.getSubjectName() + "%");
    }

    /**
     * 统计同主体、同周期、同类型的配额数量，用于新增与修改前的唯一性校验
     *
     * @param subjectType     主体类型
     * @param subjectId       主体ID，全局为0
     * @param period          统计周期
     * @param excludeQuotaId  修改时排除自身，新增传 null
     * @return 命中的配额数量
     */
    default long countBySubject(String subjectType, Long subjectId, String period, Long excludeQuotaId) {
        return this.selectCount(QueryBuilder.lambda(AiQuota.class)
            .eq(AiQuota::getSubjectType, subjectType)
            .eq(AiQuota::getSubjectId, subjectId)
            .eq(AiQuota::getPeriod, period)
            .ne(excludeQuotaId != null, AiQuota::getQuotaId, excludeQuotaId)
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
