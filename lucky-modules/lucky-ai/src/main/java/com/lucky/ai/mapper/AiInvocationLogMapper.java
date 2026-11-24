package com.lucky.ai.mapper;

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiInvocationLog;
import com.lucky.ai.domain.bo.AiInvocationLogBo;
import com.lucky.ai.domain.vo.AiInvocationLogVo;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.util.List;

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

    /**
     * 汇总某条链路的 Token 用量
     * <p>
     * 一次业务请求可能产生多条调用记录（检索向量化、多轮工具调用），按 traceId 汇总
     * 比各链路自己统计更不容易漏计。
     *
     * @param traceId 链路标识
     * @return Token 总数，无记录时为 0
     */
    default long sumTokensByTraceId(String traceId) {
        if (StringUtils.isBlank(traceId)) {
            return 0L;
        }
        List<Object> values = this.selectObjs(new QueryWrapper<AiInvocationLog>()
            .select("coalesce(sum(total_tokens), 0)")
            .eq("trace_id", traceId));
        if (CollUtil.isEmpty(values)) {
            return 0L;
        }
        Object value = values.get(0);
        return value instanceof Number number ? number.longValue() : 0L;
    }

}
