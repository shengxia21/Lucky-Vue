package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiInvocationLog;
import com.lucky.ai.domain.bo.AiInvocationLogBo;
import com.lucky.ai.domain.vo.AiInvocationLogVo;
import com.lucky.ai.mapper.AiInvocationLogMapper;
import com.lucky.ai.quota.ModelPriceCache;
import com.lucky.common.ai.model.AiUsage;
import com.lucky.common.mybatis.core.page.PageQuery;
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
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 调用日志落库
 * <p>
 * 成本是在这里算出来并落库的：评测的单次花费、审计页的费用统计都从这里取数。
 * 一旦漏写，页面上全是 0，而且不会报错——所以单独钉一个用例。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiInvocationLogServiceImplTest {

    @Mock
    private AiInvocationLogMapper logMapper;
    @Mock
    private ModelPriceCache modelPriceCache;
    @Mock
    private UserService userService;

    @InjectMocks
    private AiInvocationLogServiceImpl logService;

    @Test
    @DisplayName("按模型单价计算成本并随日志落库")
    void writesCostWithLog() {
        when(modelPriceCache.cost(1L, 100, 50)).thenReturn(new BigDecimal("0.0006"));

        logService.accept(new AiUsage("trace-1", "chat", 9L, 3L, 2L, 1L,
            "gpt-4o-mini", "openai", 100, 50, 120L, true, null));

        ArgumentCaptor<AiInvocationLog> captor = ArgumentCaptor.forClass(AiInvocationLog.class);
        verify(logMapper).insert(captor.capture());
        AiInvocationLog entity = captor.getValue();
        assertThat(entity.getCost()).isEqualByComparingTo("0.0006");
        assertThat(entity.getTotalTokens()).isEqualTo(150);
        assertThat(entity.getTraceId()).isEqualTo("trace-1");
    }

    @Test
    @DisplayName("列表：用户昵称由后端按ID回填，系统调用与已删除用户留空")
    void fillsUserNameForList() {
        Page<AiInvocationLogVo> page = new Page<>();
        AiInvocationLogVo system = new AiInvocationLogVo();
        AiInvocationLogVo mine = new AiInvocationLogVo();
        mine.setUserId(9L);
        AiInvocationLogVo removed = new AiInvocationLogVo();
        removed.setUserId(404L);
        page.setRecords(List.of(system, mine, removed));
        when(logMapper.selectPageLogList(any(), any())).thenReturn(page);
        when(userService.selectUserNicksByIds(Set.of(9L, 404L))).thenReturn(Map.of(9L, "测试用户"));

        List<AiInvocationLogVo> rows = logService.queryPage(new AiInvocationLogBo(), new PageQuery(10, 1)).getRows().stream().toList();

        assertThat(rows).extracting(AiInvocationLogVo::getUserName).containsExactly(null, "测试用户", null);
    }

}
