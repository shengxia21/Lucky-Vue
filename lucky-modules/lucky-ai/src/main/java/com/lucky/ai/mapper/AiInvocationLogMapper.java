package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiInvocationLog;
import com.lucky.ai.domain.bo.AiInvocationLogBo;
import com.lucky.ai.domain.vo.AiInvocationLogVo;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

/**
 * AI 调用日志数据层
 *
 * @author lucky
 */
public interface AiInvocationLogMapper extends BaseMapperPlus<AiInvocationLog, AiInvocationLogVo> {

    /**
     * 分页查询调用日志
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return 日志分页数据
     */
    default Page<AiInvocationLogVo> selectPageLogList(Page<AiInvocationLog> page, AiInvocationLogBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiInvocationLog.class)
            .eqIfText(AiInvocationLog::getScene, bo.getScene())
            .eqIfPresent(AiInvocationLog::getModelId, bo.getModelId())
            .eqIfText(AiInvocationLog::getStatus, bo.getStatus())
            .eqIfText(AiInvocationLog::getTraceId, bo.getTraceId())
            .orderByDesc(AiInvocationLog::getCreateTime)
            .build());
    }

}
