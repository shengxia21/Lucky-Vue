package com.lucky.ai.service;

import com.lucky.ai.domain.vo.AiEvalResultVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

/**
 * AI 评测结果明细服务 ai_eval_result
 * <p>
 * 明细由评测执行器写入，这里只提供查询，不开放新增与修改入口。
 *
 * @author lucky
 */
public interface IAiEvalResultService {

    /**
     * 分页查询某个批次的明细结果
     *
     * @param runId     批次ID
     * @param pageQuery 分页参数
     * @return 明细分页结果，按入库顺序返回
     */
    PageResult<AiEvalResultVo> queryPage(Long runId, PageQuery pageQuery);

}
