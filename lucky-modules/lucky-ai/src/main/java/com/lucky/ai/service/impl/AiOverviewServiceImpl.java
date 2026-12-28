package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.lucky.ai.api.AiScenes;
import com.lucky.ai.domain.AiAgent;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.domain.AiModel;
import com.lucky.ai.domain.AiProvider;
import com.lucky.ai.domain.bo.AiInvocationLogBo;
import com.lucky.ai.domain.bo.AiOverviewBo;
import com.lucky.ai.domain.bo.AiQuotaBo;
import com.lucky.ai.domain.vo.AiQuotaVo;
import com.lucky.ai.domain.vo.AiOverviewDashboardVo;
import com.lucky.ai.domain.vo.AiInvocationStatisticsVo;
import com.lucky.ai.domain.vo.AiOverviewSummaryVo;
import com.lucky.ai.enums.AiApprovalStatus;
import com.lucky.ai.enums.DocParseStatus;
import com.lucky.ai.enums.QuotaPeriod;
import com.lucky.ai.enums.QuotaSubjectType;
import com.lucky.ai.enums.TrafficSource;
import com.lucky.ai.mapper.AiAgentMapper;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiEvalRunMapper;
import com.lucky.ai.mapper.AiInvocationLogMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.mapper.AiProviderMapper;
import com.lucky.ai.mapper.AiQuotaMapper;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import com.lucky.ai.service.IAiOverviewService;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.core.query.QueryBuilder;
import com.lucky.system.api.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AI 运营概览服务实现
 * <p>
 * 指标口径与调用日志、配额、审批、文档、评测各自页面的查询保持一致：
 * 调用与审批走 Mapper 上的数据权限，配额与文档按全局口径统计，概览只做聚合与展示，不复制明细。
 *
 * @author lucky
 */
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiOverviewServiceImpl implements IAiOverviewService {

    private static final DateTimeFormatter DATE_TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final int DEFAULT_DAYS = 7;

    private static final int MAX_DAYS = 90;

    private static final int RANKING_LIMIT = 10;

    private static final int FAILURE_REASON_LIMIT = 8;

    /**
     * 模型未取到标识时的展示前缀
     */
    private static final String MODEL_KEY_PREFIX = "模型 #";

    /**
     * 未知模型展示文案
     */
    private static final String UNKNOWN_MODEL_LABEL = "未知模型";

    /**
     * 未知状态或空场景的兜底展示文案
     */
    private static final String UNKNOWN_LABEL = "未知";

    /**
     * 场景为空的兜底展示文案
     */
    private static final String UNMARKED_SCENE_LABEL = "未标记";

    private final AiInvocationLogMapper logMapper;
    private final AiQuotaMapper quotaMapper;
    private final AiToolInvocationMapper toolInvocationMapper;
    private final AiDocumentMapper documentMapper;
    private final AiEvalRunMapper evalRunMapper;
    private final AiProviderMapper providerMapper;
    private final AiModelMapper modelMapper;
    private final AiKnowledgeBaseMapper knowledgeBaseMapper;
    private final AiAgentMapper agentMapper;
    private final UserService userService;

    @Override
    public AiOverviewSummaryVo summary() {
        return summary(null);
    }

    @Override
    public AiOverviewSummaryVo summary(String source) {
        TrafficSource trafficSource = resolveSource(source);
        String traffic = trafficSource.getCode();
        LocalDateTime end = LocalDateTime.now();
        LocalDateTime begin = end.toLocalDate().minusDays(DEFAULT_DAYS - 1L).atStartOfDay();
        AiInvocationStatisticsVo statistics = statistics(begin, end, traffic);

        AiOverviewSummaryVo summary = new AiOverviewSummaryVo();
        summary.setSource(traffic);
        long calls = longOf(statistics.getTotal());
        summary.setCalls(calls);
        summary.setSuccessRate(percent(longOf(statistics.getSuccessCount()), calls));
        summary.setTokens(longOf(statistics.getTotalTokens()));
        summary.setCost(decimalOf(statistics.getTotalCost()));
        summary.setTrend(toSummaryTrend(logMapper.selectTrendByRange(begin, end, false, traffic)));
        summary.setPendingApprovals(toolInvocationMapper.selectPendingCount());
        summary.setFailedDocuments(documentMapper.selectFailedCount());
        // 评测流量不占用生产配额，评测口径下不展示生产配额仪表
        summary.setQuota(trafficSource == TrafficSource.EVAL
            ? null : toSummaryQuota(selectGlobalQuota(QuotaPeriod.MONTHLY)));
        summary.setCapability(buildCapability());
        return summary;
    }

    @Override
    public AiOverviewDashboardVo dashboard(AiOverviewBo query) {
        LocalDateTime[] range = resolveRange(query);
        LocalDateTime begin = range[0];
        LocalDateTime end = range[1];
        boolean hourly = resolveHourly(query, begin, end);
        TrafficSource trafficSource = resolveSource(query == null ? null : query.getSource());
        String traffic = trafficSource.getCode();

        AiOverviewDashboardVo dashboard = new AiOverviewDashboardVo();
        dashboard.setSource(traffic);
        AiInvocationStatisticsVo statistics = statistics(begin, end, traffic);
        long calls = longOf(statistics.getTotal());

        AiOverviewDashboardVo.Metric metrics = new AiOverviewDashboardVo.Metric();
        metrics.setCalls(calls);
        metrics.setSuccessRate(percent(longOf(statistics.getSuccessCount()), calls));
        metrics.setTokens(longOf(statistics.getTotalTokens()));
        metrics.setCost(decimalOf(statistics.getTotalCost()));
        metrics.setAvgLatency(longOf(statistics.getAvgLatency()));
        dashboard.setMetrics(metrics);

        dashboard.setTrend(toDashboardTrend(logMapper.selectTrendByRange(begin, end, hourly, traffic)));
        dashboard.setScenes(toDistributions(logMapper.selectSceneDistribution(begin, end, traffic), true));
        dashboard.setModels(toDistributions(logMapper.selectModelDistribution(begin, end, traffic), false));
        dashboard.setApprovalStatus(toApprovalDistributions(toolInvocationMapper.selectStatusDistribution(begin, end)));
        dashboard.setDocParseStatus(toDocumentStatuses(documentMapper.selectParseStatusDistribution()));
        // 评测流量不走配额，评测口径下不展示生产配额
        dashboard.setQuotas(trafficSource == TrafficSource.EVAL ? List.of() : toQuotas(selectGlobalQuotaList()));
        dashboard.setEvalTrend(toEvalTrend(evalRunMapper.selectDailyQualityTrend(begin, end)));
        dashboard.setUserRanking(toRanking(logMapper.selectUserRanking(begin, end, RANKING_LIMIT, traffic)));
        dashboard.setFailureReasons(toFailureReasons(
            logMapper.selectFailureReasons(begin, end, FAILURE_REASON_LIMIT, traffic)));
        dashboard.setPendingApprovals(toolInvocationMapper.selectPendingCount());
        dashboard.setDocumentCount(dashboard.getDocParseStatus().stream().mapToLong(AiOverviewDashboardVo.DocumentStatus::getDocCount).sum());
        dashboard.setChunkCount(dashboard.getDocParseStatus().stream().mapToLong(AiOverviewDashboardVo.DocumentStatus::getChunkCount).sum());
        return dashboard;
    }

    /**
     * 当前数据范围内的调用汇总，口径与调用日志页一致
     */
    private AiInvocationStatisticsVo statistics(LocalDateTime begin, LocalDateTime end, String source) {
        AiInvocationLogBo bo = new AiInvocationLogBo();
        bo.getParams().put("beginTime", begin);
        bo.getParams().put("endTime", end);
        bo.setSource(source);
        return logMapper.selectStatistics(bo);
    }

    /**
     * 归一化流量口径：默认生产流量，排除评测调用；支持只查看评测或全部
     */
    private TrafficSource resolveSource(String source) {
        return TrafficSource.resolve(source);
    }

    /**
     * 解析前端传入的时间范围：缺省取近 7 天，起止颠倒时回退到近 7 天，最大跨度限制 90 天
     */
    private LocalDateTime[] resolveRange(AiOverviewBo query) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime end = parseDateTime(query == null ? null : query.getEndTime(), now);
        LocalDateTime defaultBegin = end.toLocalDate().minusDays(DEFAULT_DAYS - 1L).atStartOfDay();
        LocalDateTime begin = parseDateTime(query == null ? null : query.getBeginTime(), defaultBegin);
        if (begin.isAfter(end)) {
            begin = defaultBegin;
        }
        LocalDateTime earliest = end.minusDays(MAX_DAYS);
        if (begin.isBefore(earliest)) {
            begin = earliest;
        }
        return new LocalDateTime[]{begin, end};
    }

    /**
     * 决定趋势按小时还是按天分桶：显式指定优先，否则 48 小时内按小时
     */
    private boolean resolveHourly(AiOverviewBo query, LocalDateTime begin, LocalDateTime end) {
        String granularity = query == null ? null : query.getGranularity();
        if ("hour".equalsIgnoreCase(granularity)) {
            return true;
        }
        if ("day".equalsIgnoreCase(granularity)) {
            return false;
        }
        return ChronoUnit.HOURS.between(begin, end) <= 48;
    }

    private LocalDateTime parseDateTime(String value, LocalDateTime fallback) {
        if (StringUtils.isBlank(value)) {
            return fallback;
        }
        try {
            return LocalDateTime.parse(value.trim(), DATE_TIME_FORMATTER);
        } catch (DateTimeParseException e) {
            return fallback;
        }
    }

    private List<AiOverviewSummaryVo.TrendPoint> toSummaryTrend(List<Map<String, Object>> rows) {
        List<AiOverviewSummaryVo.TrendPoint> points = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            AiOverviewSummaryVo.TrendPoint point = new AiOverviewSummaryVo.TrendPoint();
            point.setBucket(textOf(row.get("bucket")));
            point.setCalls(longOf(row.get("total_calls")));
            point.setTokens(longOf(row.get("total_tokens")));
            points.add(point);
        }
        return points;
    }

    private List<AiOverviewDashboardVo.TrendPoint> toDashboardTrend(List<Map<String, Object>> rows) {
        List<AiOverviewDashboardVo.TrendPoint> points = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            AiOverviewDashboardVo.TrendPoint point = new AiOverviewDashboardVo.TrendPoint();
            point.setBucket(textOf(row.get("bucket")));
            point.setCalls(longOf(row.get("total_calls")));
            point.setSuccessCalls(longOf(row.get("success_calls")));
            point.setTokens(longOf(row.get("total_tokens")));
            point.setCost(decimalOf(row.get("total_cost")));
            points.add(point);
        }
        return points;
    }

    /**
     * 场景与模型分布：场景需要翻译成中文，模型直接用 model_key 展示
     */
    private List<AiOverviewDashboardVo.Distribution> toDistributions(List<Map<String, Object>> rows, boolean sceneKey) {
        List<AiOverviewDashboardVo.Distribution> list = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            AiOverviewDashboardVo.Distribution item = new AiOverviewDashboardVo.Distribution();
            String key = sceneKey ? textOf(row.get("scene")) : textOf(row.get("model_key"));
            if (!sceneKey && key.isBlank()) {
                key = MODEL_KEY_PREFIX + textOf(row.get("model_id"));
            }
            item.setKey(key);
            item.setLabel(sceneKey ? sceneLabel(key) : key.isBlank() ? UNKNOWN_MODEL_LABEL : key);
            item.setCount(longOf(row.get("total_calls")));
            item.setTokens(longOf(row.get("total_tokens")));
            item.setCost(decimalOf(row.get("total_cost")));
            list.add(item);
        }
        return list;
    }

    private List<AiOverviewDashboardVo.Distribution> toApprovalDistributions(List<Map<String, Object>> rows) {
        List<AiOverviewDashboardVo.Distribution> list = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            String status = textOf(row.get("status"));
            AiOverviewDashboardVo.Distribution item = new AiOverviewDashboardVo.Distribution();
            item.setKey(status);
            item.setLabel(approvalLabel(status));
            item.setCount(longOf(row.get("total")));
            list.add(item);
        }
        return list;
    }

    private List<AiOverviewDashboardVo.DocumentStatus> toDocumentStatuses(List<Map<String, Object>> rows) {
        List<AiOverviewDashboardVo.DocumentStatus> list = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            String status = textOf(row.get("parse_status"));
            AiOverviewDashboardVo.DocumentStatus item = new AiOverviewDashboardVo.DocumentStatus();
            item.setStatus(status);
            item.setLabel(documentLabel(status));
            item.setDocCount(longOf(row.get("doc_count")));
            item.setChunkCount(longOf(row.get("chunk_count")));
            list.add(item);
        }
        return list;
    }

    private List<AiOverviewDashboardVo.EvalDailyPoint> toEvalTrend(List<Map<String, Object>> rows) {
        List<AiOverviewDashboardVo.EvalDailyPoint> list = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            AiOverviewDashboardVo.EvalDailyPoint point = new AiOverviewDashboardVo.EvalDailyPoint();
            point.setBucket(textOf(row.get("bucket")));
            point.setPassRate(decimalOrNull(row.get("pass_rate")));
            point.setDocHitRate(decimalOrNull(row.get("doc_hit_rate")));
            point.setRunCount(longOf(row.get("run_count")));
            list.add(point);
        }
        return list;
    }

    private List<AiOverviewDashboardVo.Ranking> toRanking(List<Map<String, Object>> rows) {
        Set<Long> userIds = rows.stream()
            .map(row -> longOf(row.get("user_id")))
            .filter(userId -> userId > 0)
            .collect(Collectors.toSet());
        Map<Long, String> names = userIds.isEmpty() ? Map.of() : userService.selectUserNicksByIds(userIds);

        List<AiOverviewDashboardVo.Ranking> list = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            Long userId = longOf(row.get("user_id"));
            AiOverviewDashboardVo.Ranking item = new AiOverviewDashboardVo.Ranking();
            item.setUserId(userId);
            item.setUserName(names.get(userId));
            item.setCalls(longOf(row.get("total_calls")));
            item.setTokens(longOf(row.get("total_tokens")));
            item.setCost(decimalOf(row.get("total_cost")));
            list.add(item);
        }
        return list;
    }

    private List<AiOverviewDashboardVo.FailureReason> toFailureReasons(List<Map<String, Object>> rows) {
        List<AiOverviewDashboardVo.FailureReason> list = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            AiOverviewDashboardVo.FailureReason item = new AiOverviewDashboardVo.FailureReason();
            item.setReason(textOf(row.get("reason")));
            item.setCount(longOf(row.get("total")));
            list.add(item);
        }
        return list;
    }

    /**
     * 全局月度配额，未配置时返回 null
     */
    private AiQuotaVo selectGlobalQuota(QuotaPeriod period) {
        AiQuotaBo bo = new AiQuotaBo();
        bo.setSubjectType(QuotaSubjectType.GLOBAL.getCode());
        bo.setPeriod(period.getCode());
        bo.setStatus(SystemConstants.NORMAL);
        List<AiQuotaVo> quotas = quotaMapper.selectGlobalQuotaList(bo);
        return quotas.isEmpty() ? null : quotas.get(0);
    }

    /**
     * 全局配额列表（日/月），用于概览页的配额仪表盘
     */
    private List<AiQuotaVo> selectGlobalQuotaList() {
        AiQuotaBo bo = new AiQuotaBo();
        bo.setSubjectType(QuotaSubjectType.GLOBAL.getCode());
        bo.setStatus(SystemConstants.NORMAL);
        return quotaMapper.selectGlobalQuotaList(bo);
    }

    private AiOverviewSummaryVo.QuotaUsage toSummaryQuota(AiQuotaVo quota) {
        if (quota == null) {
            return null;
        }
        AiOverviewSummaryVo.QuotaUsage usage = new AiOverviewSummaryVo.QuotaUsage();
        usage.setSubjectType(quota.getSubjectType());
        usage.setPeriod(quota.getPeriod());
        usage.setTokenLimit(longOf(quota.getTokenLimit()));
        usage.setUsedTokens(longOf(quota.getUsedTokens()));
        usage.setCostLimit(decimalOf(quota.getCostLimit()));
        usage.setUsedCost(decimalOf(quota.getUsedCost()));
        return usage;
    }

    private List<AiOverviewDashboardVo.QuotaUsage> toQuotas(List<AiQuotaVo> quotas) {
        List<AiOverviewDashboardVo.QuotaUsage> list = new ArrayList<>(quotas.size());
        for (AiQuotaVo quota : quotas) {
            AiOverviewDashboardVo.QuotaUsage usage = new AiOverviewDashboardVo.QuotaUsage();
            usage.setSubjectType(quota.getSubjectType());
            usage.setPeriod(quota.getPeriod());
            usage.setTokenLimit(longOf(quota.getTokenLimit()));
            usage.setUsedTokens(longOf(quota.getUsedTokens()));
            usage.setCostLimit(decimalOf(quota.getCostLimit()));
            usage.setUsedCost(decimalOf(quota.getUsedCost()));
            list.add(usage);
        }
        return list;
    }

    private AiOverviewSummaryVo.Capability buildCapability() {
        AiOverviewSummaryVo.Capability capability = new AiOverviewSummaryVo.Capability();
        capability.setProviderCount(providerMapper.selectCount(QueryBuilder.lambda(AiProvider.class)
            .eq(AiProvider::getStatus, SystemConstants.NORMAL)
            .build()));
        capability.setModelCount(modelMapper.selectCount(QueryBuilder.lambda(AiModel.class)
            .eq(AiModel::getStatus, SystemConstants.NORMAL)
            .build()));
        capability.setKnowledgeBaseCount(knowledgeBaseMapper.selectCount(QueryBuilder.lambda(AiKnowledgeBase.class)
            .eq(AiKnowledgeBase::getStatus, SystemConstants.NORMAL)
            .build()));
        capability.setAgentCount(agentMapper.selectCount(QueryBuilder.lambda(AiAgent.class)
            .eq(AiAgent::getStatus, SystemConstants.NORMAL)
            .build()));
        return capability;
    }

    private String sceneLabel(String scene) {
        if (AiScenes.isEval(scene)) {
            return "评测·" + sceneLabel(AiScenes.routeScene(scene));
        }
        if (StringUtils.isBlank(scene)) {
            return UNMARKED_SCENE_LABEL;
        }
        return switch (scene) {
            case AiScenes.CHAT -> "通用对话";
            case AiScenes.RAG -> "知识库问答";
            case AiScenes.TEST -> "连通测试";
            default -> scene;
        };
    }

    private String approvalLabel(String status) {
        AiApprovalStatus approvalStatus = AiApprovalStatus.ofNullable(status);
        return approvalStatus == null ? unknownLabel(status) : approvalStatus.getLabel();
    }

    private String documentLabel(String status) {
        DocParseStatus parseStatus = DocParseStatus.ofNullable(status);
        return parseStatus == null ? unknownLabel(status) : parseStatus.getLabel();
    }

    private String unknownLabel(String status) {
        return StringUtils.isBlank(status) ? UNKNOWN_LABEL : status;
    }

    private int percent(long part, long total) {
        return total <= 0 ? 0 : (int) Math.round(part * 100.0 / total);
    }

    private static long longOf(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value == null) {
            return 0L;
        }
        try {
            return Long.parseLong(value.toString());
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static BigDecimal decimalOrNull(Object value) {
        return value == null ? null : decimalOf(value);
    }

    private static BigDecimal decimalOf(Object value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        if (value instanceof Number number) {
            return BigDecimal.valueOf(number.doubleValue());
        }
        try {
            return new BigDecimal(value.toString());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    private static String textOf(Object value) {
        return value == null ? "" : value.toString();
    }

}
