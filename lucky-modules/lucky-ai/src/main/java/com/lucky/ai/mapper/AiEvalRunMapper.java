package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiEvalRun;
import com.lucky.ai.domain.bo.AiEvalRunBo;
import com.lucky.ai.domain.vo.AiEvalRunVo;
import com.lucky.ai.enums.EvalRunStatus;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.time.LocalDateTime;
import java.util.List;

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
     * @param bo   查询条件，可按数据集、状态、开始时间区间过滤
     * @return 批次分页数据
     */
    default Page<AiEvalRunVo> selectPageRunList(Page<AiEvalRun> page, AiEvalRunBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiEvalRun.class)
            .eqIfPresent(AiEvalRun::getDatasetId, bo.getDatasetId())
            .eqIfText(AiEvalRun::getStatus, bo.getStatus())
            .betweenParams(AiEvalRun::getStartTime, bo.getParams(), "beginTime", "endTime")
            .orderByDesc(AiEvalRun::getCreateTime)
            .build());
    }

    /**
     * 查询指定数据集下运行中的批次
     * <p>
     * 同一数据集同时只允许一个批次在跑，否则两批任务会互相覆盖统计结果。
     * 这里返回实体而不是数量：调用方还要判断这条记录对应的是「本进程真的在跑」
     * 还是「上次进程遗留」，只拿数量没法区分。
     *
     * @param datasetId 数据集ID
     * @return 运行中的批次
     */
    default List<AiEvalRun> selectRunningByDatasetId(Long datasetId) {
        return this.selectList(QueryBuilder.lambda(AiEvalRun.class)
            .eq(AiEvalRun::getDatasetId, datasetId)
            .eq(AiEvalRun::getStatus, EvalRunStatus.RUNNING.getCode())
            .build());
    }

    /**
     * 查询全部运行中的批次，用于启动时回收上次进程的残留
     *
     * @return 运行中的批次
     */
    default List<AiEvalRun> selectRunningList() {
        return this.selectList(QueryBuilder.lambda(AiEvalRun.class)
            .eq(AiEvalRun::getStatus, EvalRunStatus.RUNNING.getCode())
            .build());
    }

    /**
     * 把批次标记为异常结束（取消 / 回收）
     * <p>
     * 只改状态、原因与结束时间，不动统计字段：已完成用例的数量与通过数仍然有效，
     * 页面据此能看到「跑到第几条被中断」。
     *
     * @param runId    批次ID
     * @param status   目标状态
     * @param errorMsg 结束原因
     * @param endTime  结束时间
     * @return 影响行数
     */
    default int markInterrupted(Long runId, String status, String errorMsg, LocalDateTime endTime) {
        return this.lambda()
            .eq(AiEvalRun::getRunId, runId)
            .set(AiEvalRun::getStatus, status)
            .set(AiEvalRun::getErrorMsg, errorMsg)
            .set(AiEvalRun::getEndTime, endTime)
            .updateCount();
    }

}
