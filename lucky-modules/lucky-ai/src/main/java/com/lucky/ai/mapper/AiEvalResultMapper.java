package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiEvalResult;
import com.lucky.ai.domain.vo.AiEvalResultVo;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

/**
 * AI 评测结果明细数据层
 * <p>
 * 明细只追加不修改，因此这里只提供按批次读取，不提供更新入口。
 *
 * @author lucky
 */
public interface AiEvalResultMapper extends BaseMapperPlus<AiEvalResult, AiEvalResultVo> {

    /**
     * 分页查询某个批次的明细结果，按入库顺序展示
     *
     * @param page  分页参数
     * @param runId 批次ID
     * @return 明细分页数据
     */
    default Page<AiEvalResultVo> selectPageResultList(Page<AiEvalResult> page, Long runId) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiEvalResult.class)
            .eq(AiEvalResult::getRunId, runId)
            .orderByAsc(AiEvalResult::getCreateTime)
            .build());
    }

}
