package com.lucky.ai.mapper;

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiInvocationLog;
import com.lucky.ai.domain.bo.AiInvocationLogBo;
import com.lucky.ai.domain.vo.AiInvocationLogVo;
import com.lucky.ai.enums.AiInvocationStatus;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.annotation.DataColumn;
import com.lucky.common.mybatis.annotation.DataPermission;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.LambdaQueryBuilder;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 调用日志数据层
 *
 * @author lucky
 */
public interface AiInvocationLogMapper extends BaseMapperPlus<AiInvocationLog, AiInvocationLogVo> {

    /**
     * 分页查询调用日志
     * <p>
     * 按角色数据范围过滤：部门维度看 {@code dept_id}，仅本人看 {@code user_id}，
     * 与系统模块用户列表的口径一致。没有归属人的系统调用（定时任务、后台索引）对非全量范围的角色不可见。
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return 日志分页数据
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = "dept_id"),
        @DataColumn(key = "userName", value = "user_id")
    })
    default Page<AiInvocationLogVo> selectPageLogList(Page<AiInvocationLog> page, AiInvocationLogBo bo) {
        return this.selectVoPage(page, buildConditions(bo)
            .orderByDesc(AiInvocationLog::getCreateTime)
            .build());
    }

    /**
     * 按当前筛选条件汇总
     * <p>
     * 汇总走独立聚合查询而不是把分页结果加起来：审计页要的是「这一段时间一共花了多少」，
     * 不能只统计当前页。成功数单独统计一次，避免在 select 中拼 case when 这类原生 SQL。
     * 数据范围与列表保持同一口径，否则卡片上的总数会比列表能看到的多出一截。
     *
     * @param bo 查询条件
     * @return 调用数、成功数、失败数、Token、平均耗时
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = "dept_id"),
        @DataColumn(key = "userName", value = "user_id")
    })
    default Map<String, Object> selectStatistics(AiInvocationLogBo bo) {
        List<Map<String, Object>> rows = this.selectMaps(buildConditions(bo)
            .selectCountAll("total")
            .selectSum(AiInvocationLog::getTotalTokens, "total_tokens")
            .selectSum(AiInvocationLog::getCost, "total_cost")
            .selectAvg(AiInvocationLog::getLatencyMs, "avg_latency")
            .build());
        Map<String, Object> row = rows.isEmpty() ? Map.of() : rows.get(0);

        long total = longOf(row.get("total"));
        long success = this.selectCount(buildConditions(bo)
            .eq(AiInvocationLog::getStatus, AiInvocationStatus.SUCCESS.getCode())
            .build());

        Map<String, Object> statistics = new HashMap<>(5);
        statistics.put("total", total);
        statistics.put("successCount", success);
        statistics.put("failCount", Math.max(0, total - success));
        statistics.put("totalTokens", longOf(row.get("total_tokens")));
        statistics.put("totalCost", BigDecimal.ZERO.add(decimalOf(row.get("total_cost"))));
        statistics.put("avgLatency", Math.round(doubleOf(row.get("avg_latency"))));
        return statistics;
    }

    /**
     * 汇总某条链路的 Token 用量
     * <p>
     * 一次业务请求可能产生多条调用记录（检索向量化、多轮工具调用），按 traceId 汇总
     * 比各链路自己统计更不容易漏计。无记录时 sum 返回 null，统一按 0 处理。
     *
     * @param traceId 链路标识
     * @return Token 总数，无记录时为 0
     */
    default long sumTokensByTraceId(String traceId) {
        if (StringUtils.isBlank(traceId)) {
            return 0L;
        }
        List<Object> values = this.selectObjs(QueryBuilder.lambda(AiInvocationLog.class)
            .selectSum(AiInvocationLog::getTotalTokens)
            .eq(AiInvocationLog::getTraceId, traceId)
            .build());
        if (CollUtil.isEmpty(values) || values.get(0) == null) {
            return 0L;
        }
        Object value = values.get(0);
        return value instanceof Number number ? number.longValue() : 0L;
    }

    /**
     * 汇总某条链路的成本
     * <p>
     * 与 {@link #sumTokensByTraceId} 同样按 traceId 聚合：一次评测用例可能包含检索向量化与
     * 多轮工具调用，成本分散在多条日志里，只有汇总才能得到真实单次花费。
     *
     * @param traceId 链路标识
     * @return 成本合计（元），无记录时为 0
     */
    default BigDecimal sumCostByTraceId(String traceId) {
        if (StringUtils.isBlank(traceId)) {
            return BigDecimal.ZERO;
        }
        List<Object> values = this.selectObjs(QueryBuilder.lambda(AiInvocationLog.class)
            .selectSum(AiInvocationLog::getCost)
            .eq(AiInvocationLog::getTraceId, traceId)
            .build());
        if (CollUtil.isEmpty(values) || values.get(0) == null) {
            return BigDecimal.ZERO;
        }
        Object value = values.get(0);
        return value instanceof BigDecimal decimal ? decimal : new BigDecimal(value.toString());
    }

    /**
     * 统一的筛选条件，列表与统计共用，避免两边条件写歪导致「列表和汇总对不上」
     */
    private LambdaQueryBuilder<AiInvocationLog> buildConditions(AiInvocationLogBo bo) {
        return QueryBuilder.lambda(AiInvocationLog.class)
            .eqIfPresent(AiInvocationLog::getUserId, bo.getUserId())
            .eqIfPresent(AiInvocationLog::getDeptId, bo.getDeptId())
            .eqIfText(AiInvocationLog::getScene, bo.getScene())
            .eqIfPresent(AiInvocationLog::getModelId, bo.getModelId())
            .eqIfText(AiInvocationLog::getStatus, bo.getStatus())
            .eqIfText(AiInvocationLog::getTraceId, bo.getTraceId())
            .geIfPresent(AiInvocationLog::getCreateTime, bo.getBeginTime())
            .leIfPresent(AiInvocationLog::getCreateTime, bo.getEndTime());
    }

    private static long longOf(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }

    private static double doubleOf(Object value) {
        return value instanceof Number number ? number.doubleValue() : 0D;
    }

    private static BigDecimal decimalOf(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        return value instanceof BigDecimal decimal ? decimal : new BigDecimal(value.toString());
    }

}
