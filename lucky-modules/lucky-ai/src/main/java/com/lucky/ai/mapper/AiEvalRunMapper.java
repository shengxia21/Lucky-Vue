package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiEvalRun;
import com.lucky.ai.domain.bo.AiEvalRunBo;
import com.lucky.ai.domain.vo.AiEvalRunVo;
import com.lucky.ai.enums.EvalRunStatus;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

/**
 * AI 评测运行批次数据层
 *
 * @author lucky
 */
public interface AiEvalRunMapper extends BaseMapperPlus<AiEvalRun, AiEvalRunVo> {

    /**
     * 分页查询运行批次
     *
     * @param page 分页参数
     * @param bo   查询条件，可按数据集、状态过滤
     * @return 批次分页数据
     */
    default Page<AiEvalRunVo> selectPageRunList(Page<AiEvalRun> page, AiEvalRunBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiEvalRun.class)
            .eqIfPresent(AiEvalRun::getDatasetId, bo.getDatasetId())
            .eqIfText(AiEvalRun::getStatus, bo.getStatus())
            .orderByDesc(AiEvalRun::getCreateTime)
            .build());
    }

    /**
     * 统计数据集下运行中的批次数量
     * <p>
     * 同一数据集同时只允许一个批次在跑，否则两批任务会互相覆盖统计结果。
     *
     * @param datasetId 数据集ID
     * @return 运行中的批次数量
     */
    default long countRunningByDatasetId(Long datasetId) {
        return this.selectCount(QueryBuilder.lambda(AiEvalRun.class)
            .eq(AiEvalRun::getDatasetId, datasetId)
            .eq(AiEvalRun::getStatus, EvalRunStatus.RUNNING.getCode())
            .build());
    }

}
