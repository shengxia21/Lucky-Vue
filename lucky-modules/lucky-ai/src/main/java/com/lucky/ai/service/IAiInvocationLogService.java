package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiInvocationLogBo;
import com.lucky.ai.domain.vo.AiInvocationLogVo;
import com.lucky.ai.domain.vo.AiInvocationStatisticsVo;
import com.lucky.common.ai.model.AiUsage;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

/**
 * AI 调用日志服务
 * <p>
 * 同时作为内核用量采集端：网关每完成一次调用都会回调 {@link #accept(AiUsage)}。
 *
 * @author lucky
 */
public interface IAiInvocationLogService {

    /**
     * 采集一次调用用量
     *
     * @param usage 用量数据
     */
    void accept(AiUsage usage);

    /**
     * 分页查询调用日志
     */
    PageResult<AiInvocationLogVo> queryPage(AiInvocationLogBo bo, PageQuery pageQuery);

    /**
     * 按当前筛选条件汇总
     *
     * @param bo 查询条件，与列表保持一致
     * @return 调用数、成功数、失败数、Token、成本与平均耗时
     */
    AiInvocationStatisticsVo statistics(AiInvocationLogBo bo);

}
