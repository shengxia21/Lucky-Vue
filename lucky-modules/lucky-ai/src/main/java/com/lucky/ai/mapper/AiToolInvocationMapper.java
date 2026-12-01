package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiToolInvocation;
import com.lucky.ai.domain.bo.AiToolInvocationBo;
import com.lucky.ai.domain.vo.AiToolInvocationVo;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

/**
 * AI 工具调用记录数据层
 *
 * @author lucky
 */
public interface AiToolInvocationMapper extends BaseMapperPlus<AiToolInvocation, AiToolInvocationVo> {

    /**
     * 分页查询工具调用记录，兼作审批单列表
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return 调用记录分页数据
     */
    default Page<AiToolInvocationVo> selectPageInvocationList(Page<AiToolInvocation> page, AiToolInvocationBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiToolInvocation.class)
            .eqIfPresent(AiToolInvocation::getAgentId, bo.getAgentId())
            .eqIfText(AiToolInvocation::getToolCode, bo.getToolCode())
            .eqIfText(AiToolInvocation::getStatus, bo.getStatus())
            .eqIfText(AiToolInvocation::getTraceId, bo.getTraceId())
            .eqIfText(AiToolInvocation::getRiskLevel, bo.getRiskLevel())
            .geIfPresent(AiToolInvocation::getCreateTime, bo.getBeginTime())
            .leIfPresent(AiToolInvocation::getCreateTime, bo.getEndTime())
            .orderByDesc(AiToolInvocation::getCreateTime)
            .build());
    }

}
