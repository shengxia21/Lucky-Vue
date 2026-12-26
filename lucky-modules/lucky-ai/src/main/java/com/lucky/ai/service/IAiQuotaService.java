package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiQuotaBo;
import com.lucky.ai.domain.vo.AiQuotaVo;
import com.lucky.ai.quota.QuotaUsage;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

/**
 * AI 配额服务
 * <p>
 * 配额按「用户 → 部门 → 全局」三层生效，任一命中的配额超限即拒绝本次调用。
 * 已用量由调用结束后的用量采集异步累加，周期到期后懒重置。
 *
 * @author lucky
 */
public interface IAiQuotaService {

    /**
     * 分页查询配额列表
     *
     * @param bo        查询条件，可按主体类型、主体ID、周期、状态过滤
     * @param pageQuery 分页参数
     * @return 配额分页结果
     */
    PageResult<AiQuotaVo> queryPage(AiQuotaBo bo, PageQuery pageQuery);

    /**
     * 新增配额
     * <p>
     * 全局配额的主体ID固定为0；部门与用户配额必须指定主体ID。
     * 重置时间按周期自动推算，已用量从0开始。
     *
     * @param bo 配额信息
     * @return 是否成功
     */
    Boolean insert(AiQuotaBo bo);

    /**
     * 修改配额
     * <p>
     * 只更新传入的字段，已用量由系统维护，不通过此接口变更。
     *
     * @param bo 配额信息
     * @return 是否成功
     */
    Boolean update(AiQuotaBo bo);

    /**
     * 批量删除配额
     *
     * @param quotaIds 配额ID数组
     * @return 是否成功
     */
    Boolean deleteByIds(Long[] quotaIds);

    /**
     * 手动重置某个配额的已用量
     * <p>
     * 用于临时放开额度，重置后已用量清零并把重置时间推到下个周期。
     *
     * @param quotaId 配额ID
     * @return 是否成功
     */
    Boolean reset(Long quotaId);

    /**
     * 调用前校验：任一命中的配额超限即抛异常
     * <p>
     * 全局配额始终参与校验；{@code userId} / {@code deptId} 为空时只校验全局层，
     * 保证没有用户归属的后台调用也受总额度约束。
     *
     * @param userId 用户ID，可为空
     * @param deptId 部门ID，可为空
     */
    void assertAvailable(Long userId, Long deptId);

    /**
     * 调用前校验并原子预扣估算用量
     * <p>
     * 带 {@code traceId} 时会在实时存储中原子完成「检查是否超限 + 预扣估算用量」，
     * 调用结束后由 {@link #release(String)} 释放，或在 {@link #accumulate(QuotaUsage)} 中按实际用量结算；
     * {@code traceId} 为空时退化为只读校验。
     *
     * @param userId  用户ID，可为空
     * @param deptId  部门ID，可为空
     * @param traceId 链路标识，可为空
     */
    void assertAvailable(Long userId, Long deptId, String traceId);

    /**
     * 释放该链路尚未结算的配额预扣
     *
     * @param traceId 链路标识
     */
    void release(String traceId);

    /**
     * 调用后累加用量
     * <p>
     * 只处理成功调用，失败调用不计费由调用方过滤。带链路标识时会把调用前的预扣
     * 按「实际用量 - 预扣量」结算差额。
     *
     * @param usage 配额计量信息，含用户、部门、模型、Token 数与链路标识
     */
    void accumulate(QuotaUsage usage);

}
