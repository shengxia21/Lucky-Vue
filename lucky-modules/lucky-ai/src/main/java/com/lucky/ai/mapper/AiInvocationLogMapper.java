package com.lucky.ai.mapper;

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.api.AiScenes;
import com.lucky.ai.domain.AiInvocationLog;
import com.lucky.ai.domain.bo.AiInvocationLogBo;
import com.lucky.ai.domain.vo.AiInvocationLogVo;
import com.lucky.ai.domain.vo.AiInvocationStatisticsVo;
import com.lucky.ai.enums.AiInvocationStatus;
import com.lucky.ai.enums.TrafficSource;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.annotation.DataColumn;
import com.lucky.common.mybatis.annotation.DataPermission;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.LambdaQueryBuilder;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * AI 调用日志数据层
 *
 * @author lucky
 */
public interface AiInvocationLogMapper extends BaseMapperPlus<AiInvocationLog, AiInvocationLogVo> {

    /**
     * 用户调用排行最多返回条数
     */
    int MAX_RANKING_LIMIT = 50;

    /**
     * 失败原因排行最多返回条数
     */
    int MAX_FAILURE_REASON_LIMIT = 20;

    /**
     * 失败原因聚合前的截断长度，避免自由文本分组过碎
     */
    int FAILURE_REASON_MAX_LENGTH = 120;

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
    default AiInvocationStatisticsVo selectStatistics(AiInvocationLogBo bo) {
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

        AiInvocationStatisticsVo statistics = new AiInvocationStatisticsVo();
        statistics.setTotal(total);
        statistics.setSuccessCount(success);
        statistics.setFailCount(Math.max(0, total - success));
        statistics.setTotalTokens(longOf(row.get("total_tokens")));
        statistics.setTotalCost(BigDecimal.ZERO.add(decimalOf(row.get("total_cost"))));
        statistics.setAvgLatency(Math.round(doubleOf(row.get("avg_latency"))));
        return statistics;
    }

    /**
     * 按时间桶统计调用趋势
     * <p>
     * 趋势图需要把一条条调用压成「天/小时」维度的序列，Lambda 包装器只能按字段分组，
     * 不能按 {@code DATE_FORMAT} 表达式分组，因此这里用字符串列名的 {@link QueryWrapper}。
     * 时间桶表达式只接受调用方传入的布尔开关，不拼接外部字符串；数据权限仍由
     * {@link DataPermission} 统一加在 {@code dept_id} / {@code user_id} 上。
     *
     * @param begin  起始时间（含）
     * @param end    结束时间（含）
     * @param hourly true 按小时分桶，false 按天分桶
     * @return 每个时间桶的调用数、成功数、Token 与成本
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = "dept_id"),
        @DataColumn(key = "userName", value = "user_id")
    })
    default List<Map<String, Object>> selectTrendByRange(LocalDateTime begin, LocalDateTime end, boolean hourly,
                                                        String source) {
        String bucket = hourly
            ? "DATE_FORMAT(create_time, '%Y-%m-%d %H:00')"
            : "DATE_FORMAT(create_time, '%Y-%m-%d')";
        QueryWrapper<AiInvocationLog> wrapper = new QueryWrapper<>();
        wrapper.select(bucket + " AS bucket",
                "COUNT(*) AS total_calls",
                "COALESCE(SUM(CASE WHEN status = '" + AiInvocationStatus.SUCCESS.getCode()
                    + "' THEN 1 ELSE 0 END), 0) AS success_calls",
                "COALESCE(SUM(total_tokens), 0) AS total_tokens",
                "COALESCE(SUM(cost), 0) AS total_cost")
            .between("create_time", begin, end);
        applyWrapperSource(wrapper, source);
        wrapper.groupBy("bucket").orderByAsc("bucket");
        return this.selectMaps(wrapper);
    }

    /**
     * 按场景统计调用分布
     *
     * @param begin  起始时间（含）
     * @param end    结束时间（含）
     * @param source 流量口径（prod / eval / all）
     * @return 场景、调用数、Token 与成本
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = "dept_id"),
        @DataColumn(key = "userName", value = "user_id")
    })
    default List<Map<String, Object>> selectSceneDistribution(LocalDateTime begin, LocalDateTime end, String source) {
        return this.selectMaps(applyLambdaSource(QueryBuilder.lambda(AiInvocationLog.class)
            .select(AiInvocationLog::getScene)
            .selectCountAll("total_calls")
            .selectSum(AiInvocationLog::getTotalTokens, "total_tokens")
            .selectSum(AiInvocationLog::getCost, "total_cost")
            .between(AiInvocationLog::getCreateTime, begin, end), source)
            .groupBy(AiInvocationLog::getScene)
            .build());
    }

    /**
     * 按模型统计调用分布
     * <p>
     * 同时带出 {@code model_key}，模型改名后历史日志仍能按当时的标识展示。
     *
     * @param begin  起始时间（含）
     * @param end    结束时间（含）
     * @param source 流量口径（prod / eval / all）
     * @return 模型、调用数、Token 与成本
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = "dept_id"),
        @DataColumn(key = "userName", value = "user_id")
    })
    default List<Map<String, Object>> selectModelDistribution(LocalDateTime begin, LocalDateTime end, String source) {
        return this.selectMaps(applyLambdaSource(QueryBuilder.lambda(AiInvocationLog.class)
            .select(AiInvocationLog::getModelId, AiInvocationLog::getModelKey)
            .selectCountAll("total_calls")
            .selectSum(AiInvocationLog::getTotalTokens, "total_tokens")
            .selectSum(AiInvocationLog::getCost, "total_cost")
            .between(AiInvocationLog::getCreateTime, begin, end), source)
            .groupBy(AiInvocationLog::getModelId, AiInvocationLog::getModelKey)
            .build());
    }

    /**
     * 按用户统计调用排行
     * <p>
     * 只返回用户ID与聚合值，昵称由业务层批量回填，避免在 SQL 里关联系统表破坏数据权限口径。
     *
     * @param begin  起始时间（含）
     * @param end    结束时间（含）
     * @param limit  返回条数
     * @param source 流量口径（prod / eval / all）
     * @return 用户、调用数、Token 与成本
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = "dept_id"),
        @DataColumn(key = "userName", value = "user_id")
    })
    default List<Map<String, Object>> selectUserRanking(LocalDateTime begin, LocalDateTime end, int limit,
                                                       String source) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_RANKING_LIMIT));
        return this.selectMaps(applyLambdaSource(QueryBuilder.lambda(AiInvocationLog.class)
            .select(AiInvocationLog::getUserId)
            .selectCountAll("total_calls")
            .selectSum(AiInvocationLog::getTotalTokens, "total_tokens")
            .selectSum(AiInvocationLog::getCost, "total_cost")
            .isNotNull(AiInvocationLog::getUserId)
            .between(AiInvocationLog::getCreateTime, begin, end), source)
            .groupBy(AiInvocationLog::getUserId)
            .apply(wrapper -> wrapper.last("ORDER BY total_calls DESC LIMIT " + safeLimit))
            .build());
    }

    /**
     * 统计失败原因排行
     * <p>
     * {@code error_msg} 是自由文本，直接分组会非常碎，这里先截断到 120 字再聚合，
     * 空原因统一归到「未记录原因」，前端只展示 Top N。
     *
     * @param begin  起始时间（含）
     * @param end    结束时间（含）
     * @param limit  返回条数
     * @param source 流量口径（prod / eval / all）
     * @return 失败原因与次数
     */
    @DataPermission({
        @DataColumn(key = "deptName", value = "dept_id"),
        @DataColumn(key = "userName", value = "user_id")
    })
    default List<Map<String, Object>> selectFailureReasons(LocalDateTime begin, LocalDateTime end, int limit,
                                                           String source) {
        int safeLimit = Math.max(1, Math.min(limit, MAX_FAILURE_REASON_LIMIT));
        QueryWrapper<AiInvocationLog> wrapper = new QueryWrapper<>();
        wrapper.select("COALESCE(NULLIF(LEFT(error_msg, " + FAILURE_REASON_MAX_LENGTH + "), ''), '未记录原因') AS reason",
                "COUNT(*) AS total")
            .eq("status", AiInvocationStatus.FAILURE.getCode())
            .between("create_time", begin, end);
        applyWrapperSource(wrapper, source);
        wrapper.groupBy("reason")
            .orderByDesc("total")
            .last("LIMIT " + safeLimit);
        return this.selectMaps(wrapper);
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
        LambdaQueryBuilder<AiInvocationLog> builder = QueryBuilder.lambda(AiInvocationLog.class)
            .eqIfPresent(AiInvocationLog::getUserId, bo.getUserId())
            .eqIfPresent(AiInvocationLog::getDeptId, bo.getDeptId())
            .eqIfText(AiInvocationLog::getScene, bo.getScene())
            .eqIfPresent(AiInvocationLog::getModelId, bo.getModelId())
            .eqIfText(AiInvocationLog::getStatus, bo.getStatus())
            .eqIfText(AiInvocationLog::getTraceId, bo.getTraceId())
            .betweenParams(AiInvocationLog::getCreateTime, bo.getParams(), "beginTime", "endTime");
        return applyLambdaSource(builder, bo.getSource());
    }

    /**
     * 按流量口径过滤：评测调用场景带 eval: 前缀，生产口径排除这些记录
     */
    private LambdaQueryBuilder<AiInvocationLog> applyLambdaSource(LambdaQueryBuilder<AiInvocationLog> builder,
                                                                  String source) {
        if (TrafficSource.EVAL.getCode().equals(source)) {
            return builder.apply("scene LIKE {0}", AiScenes.EVAL_PREFIX + "%");
        }
        if (TrafficSource.PROD.getCode().equals(source)) {
            return builder.apply("(scene IS NULL OR scene NOT LIKE {0})", AiScenes.EVAL_PREFIX + "%");
        }
        return builder;
    }

    private void applyWrapperSource(QueryWrapper<AiInvocationLog> wrapper, String source) {
        if (TrafficSource.EVAL.getCode().equals(source)) {
            wrapper.apply("scene LIKE {0}", AiScenes.EVAL_PREFIX + "%");
        } else if (TrafficSource.PROD.getCode().equals(source)) {
            wrapper.apply("(scene IS NULL OR scene NOT LIKE {0})", AiScenes.EVAL_PREFIX + "%");
        }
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
