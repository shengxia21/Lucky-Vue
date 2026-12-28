package com.lucky.ai.service.impl;

import com.lucky.ai.domain.bo.AiInvocationLogBo;
import com.lucky.ai.domain.bo.AiOverviewBo;
import com.lucky.ai.domain.vo.AiInvocationStatisticsVo;
import com.lucky.ai.domain.vo.AiOverviewDashboardVo;
import com.lucky.ai.domain.vo.AiOverviewSummaryVo;
import com.lucky.ai.mapper.AiAgentMapper;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiEvalRunMapper;
import com.lucky.ai.mapper.AiInvocationLogMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.mapper.AiProviderMapper;
import com.lucky.ai.mapper.AiQuotaMapper;
import com.lucky.ai.mapper.AiToolInvocationMapper;
import com.lucky.system.api.UserService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 运营概览的流量口径隔离
 * <p>
 * 默认生产口径排除评测调用，避免评测批次把概览的调用量、Token 与成本算进生产统计；
 * 传 eval 只看评测流量，传 all 查看全部；评测流量不占用配额，评测口径下不展示生产配额。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiOverviewServiceImplTest {

    @Mock
    private AiInvocationLogMapper logMapper;
    @Mock
    private AiQuotaMapper quotaMapper;
    @Mock
    private AiToolInvocationMapper toolInvocationMapper;
    @Mock
    private AiDocumentMapper documentMapper;
    @Mock
    private AiEvalRunMapper evalRunMapper;
    @Mock
    private AiProviderMapper providerMapper;
    @Mock
    private AiModelMapper modelMapper;
    @Mock
    private AiKnowledgeBaseMapper knowledgeBaseMapper;
    @Mock
    private AiAgentMapper agentMapper;
    @Mock
    private UserService userService;

    @InjectMocks
    private AiOverviewServiceImpl overviewService;

    @Test
    @DisplayName("概览默认生产口径：统计、趋势、分布与排行全部排除评测流量，展示生产配额")
    void dashboardDefaultsToProductionTraffic() {
        when(logMapper.selectStatistics(any())).thenReturn(stats(10L, 9L, 100L, new BigDecimal("1.2"), 50L));
        when(logMapper.selectTrendByRange(any(), any(), eq(false), eq("prod"))).thenReturn(List.of());
        when(logMapper.selectSceneDistribution(any(), any(), eq("prod"))).thenReturn(List.of(Map.of(
            "scene", "chat", "total_calls", 3, "total_tokens", 20, "total_cost", BigDecimal.ONE)));
        when(logMapper.selectModelDistribution(any(), any(), eq("prod"))).thenReturn(List.of());
        when(logMapper.selectUserRanking(any(), any(), anyInt(), eq("prod"))).thenReturn(List.of());
        when(logMapper.selectFailureReasons(any(), any(), anyInt(), eq("prod"))).thenReturn(List.of());
        when(quotaMapper.selectGlobalQuotaList(any())).thenReturn(List.of());

        AiOverviewDashboardVo dashboard = overviewService.dashboard(query(null));

        assertThat(dashboard.getSource()).isEqualTo("prod");
        ArgumentCaptor<AiInvocationLogBo> boCaptor = ArgumentCaptor.forClass(AiInvocationLogBo.class);
        verify(logMapper).selectStatistics(boCaptor.capture());
        assertThat(boCaptor.getValue().getSource()).isEqualTo("prod");
        verify(logMapper).selectTrendByRange(any(), any(), eq(false), eq("prod"));
        verify(logMapper).selectSceneDistribution(any(), any(), eq("prod"));
        verify(logMapper).selectModelDistribution(any(), any(), eq("prod"));
        verify(logMapper).selectUserRanking(any(), any(), anyInt(), eq("prod"));
        verify(logMapper).selectFailureReasons(any(), any(), anyInt(), eq("prod"));
        verify(quotaMapper).selectGlobalQuotaList(any());
        assertThat(dashboard.getScenes().get(0).getLabel()).isEqualTo("通用对话");
    }

    @Test
    @DisplayName("概览评测口径：仅统计评测流量，场景标签带“评测·”前缀，不展示生产配额")
    void dashboardCanViewEvalTrafficSeparately() {
        when(logMapper.selectStatistics(any())).thenReturn(stats(2L, 2L, 30L, new BigDecimal("0.5"), 100L));
        when(logMapper.selectTrendByRange(any(), any(), eq(false), eq("eval"))).thenReturn(List.of());
        when(logMapper.selectSceneDistribution(any(), any(), eq("eval"))).thenReturn(List.of(Map.of(
            "scene", "eval:rag", "total_calls", 2, "total_tokens", 30, "total_cost", new BigDecimal("0.5"))));
        when(logMapper.selectModelDistribution(any(), any(), eq("eval"))).thenReturn(List.of());
        when(logMapper.selectUserRanking(any(), any(), anyInt(), eq("eval"))).thenReturn(List.of());
        when(logMapper.selectFailureReasons(any(), any(), anyInt(), eq("eval"))).thenReturn(List.of());

        AiOverviewDashboardVo dashboard = overviewService.dashboard(query("eval"));

        assertThat(dashboard.getSource()).isEqualTo("eval");
        ArgumentCaptor<AiInvocationLogBo> boCaptor = ArgumentCaptor.forClass(AiInvocationLogBo.class);
        verify(logMapper).selectStatistics(boCaptor.capture());
        assertThat(boCaptor.getValue().getSource()).isEqualTo("eval");
        verify(logMapper).selectTrendByRange(any(), any(), eq(false), eq("eval"));
        assertThat(dashboard.getMetrics().getCalls()).isEqualTo(2);
        assertThat(dashboard.getScenes().get(0).getLabel()).isEqualTo("评测·知识库问答");
        assertThat(dashboard.getQuotas()).isEmpty();
        verify(quotaMapper, org.mockito.Mockito.never()).selectGlobalQuotaList(any());
    }

    @Test
    @DisplayName("概览全部口径：统计包含评测与生产，仍展示生产配额")
    void dashboardSupportsAllTraffic() {
        when(logMapper.selectStatistics(any())).thenReturn(stats(0L, 0L, 0L, BigDecimal.ZERO, 0L));
        when(logMapper.selectTrendByRange(any(), any(), eq(false), eq("all"))).thenReturn(List.of());
        when(logMapper.selectSceneDistribution(any(), any(), eq("all"))).thenReturn(List.of());
        when(logMapper.selectModelDistribution(any(), any(), eq("all"))).thenReturn(List.of());
        when(logMapper.selectUserRanking(any(), any(), anyInt(), eq("all"))).thenReturn(List.of());
        when(logMapper.selectFailureReasons(any(), any(), anyInt(), eq("all"))).thenReturn(List.of());
        when(quotaMapper.selectGlobalQuotaList(any())).thenReturn(List.of());

        AiOverviewDashboardVo dashboard = overviewService.dashboard(query("all"));

        assertThat(dashboard.getSource()).isEqualTo("all");
        verify(logMapper).selectTrendByRange(any(), any(), eq(false), eq("all"));
        verify(quotaMapper).selectGlobalQuotaList(any());
    }

    @Test
    @DisplayName("首页摘要默认生产口径，评测口径下返回空配额并只统计评测流量")
    void summarySupportsTrafficDimension() {
        givenCapability();
        when(logMapper.selectStatistics(any())).thenReturn(stats(5L, 5L, 50L, BigDecimal.TEN, 0L));
        when(logMapper.selectTrendByRange(any(), any(), eq(false), eq("eval"))).thenReturn(List.of());

        AiOverviewSummaryVo summary = overviewService.summary("eval");

        assertThat(summary.getSource()).isEqualTo("eval");
        assertThat(summary.getCalls()).isEqualTo(5);
        assertThat(summary.getQuota()).isNull();
        ArgumentCaptor<AiInvocationLogBo> boCaptor = ArgumentCaptor.forClass(AiInvocationLogBo.class);
        verify(logMapper).selectStatistics(boCaptor.capture());
        assertThat(boCaptor.getValue().getSource()).isEqualTo("eval");
        verify(logMapper).selectTrendByRange(any(), any(), eq(false), eq("eval"));
        verify(quotaMapper, org.mockito.Mockito.never()).selectGlobalQuotaList(any());
    }

    @Test
    @DisplayName("首页摘要无参调用按生产口径统计并展示生产配额")
    void summaryDefaultsToProduction() {
        givenCapability();
        when(logMapper.selectStatistics(any())).thenReturn(stats(0L, 0L, 0L, BigDecimal.ZERO, 0L));
        when(logMapper.selectTrendByRange(any(), any(), eq(false), eq("prod"))).thenReturn(List.of());
        when(quotaMapper.selectGlobalQuotaList(any())).thenReturn(List.of());

        AiOverviewSummaryVo summary = overviewService.summary();

        assertThat(summary.getSource()).isEqualTo("prod");
        verify(logMapper).selectTrendByRange(any(), any(), eq(false), eq("prod"));
        verify(quotaMapper).selectGlobalQuotaList(any());
    }

    private AiInvocationStatisticsVo stats(Long total, Long successCount, Long totalTokens,
                                           BigDecimal totalCost, Long avgLatency) {
        AiInvocationStatisticsVo vo = new AiInvocationStatisticsVo();
        vo.setTotal(total);
        vo.setSuccessCount(successCount);
        vo.setFailCount(total - successCount);
        vo.setTotalTokens(totalTokens);
        vo.setTotalCost(totalCost);
        vo.setAvgLatency(avgLatency);
        return vo;
    }

    private void givenCapability() {
        when(providerMapper.selectCount(any())).thenReturn(0L);
        when(modelMapper.selectCount(any())).thenReturn(0L);
        when(knowledgeBaseMapper.selectCount(any())).thenReturn(0L);
        when(agentMapper.selectCount(any())).thenReturn(0L);
    }

    private AiOverviewBo query(String source) {
        AiOverviewBo query = new AiOverviewBo();
        query.setBeginTime("2026-01-01 00:00:00");
        query.setEndTime("2026-01-02 00:00:00");
        query.setGranularity("day");
        query.setSource(source);
        return query;
    }

}
