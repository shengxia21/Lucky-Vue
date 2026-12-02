package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiEvalRunBo;
import com.lucky.ai.domain.vo.AiEvalRunVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

/**
 * AI 评测运行批次服务 ai_eval_run
 * <p>
 * 批次是追加型数据，保存数据集名称与目标类型快照，避免数据集改名或改配置后历史批次失真。
 * 执行细节见 {@link com.lucky.ai.eval.EvalRunner}，明细查询见 {@link IAiEvalResultService}。
 *
 * @author lucky
 */
public interface IAiEvalRunService {

    /**
     * 分页查询运行批次
     *
     * @param bo        查询条件，可按数据集、状态过滤
     * @param pageQuery 分页参数
     * @return 批次分页结果
     */
    PageResult<AiEvalRunVo> queryPage(AiEvalRunBo bo, PageQuery pageQuery);

    /**
     * 触发一次评测
     * <p>
     * 先落一条 running 批次再异步执行，页面可以立刻拿到批次ID去轮询进度。
     * 同一数据集存在运行中的批次时拒绝重复触发，避免两批任务互相覆盖统计结果。
     *
     * @param datasetId 数据集ID
     * @return 新建的批次ID
     */
    Long trigger(Long datasetId);

    /**
     * 取消运行中的批次
     * <p>
     * 协作式取消：不中断线程，只置标志，执行线程读完当前用例后停止并落库，
     * 已完成用例的明细与统计保留，状态记为「已取消」。
     *
     * @param runId 批次ID
     * @return 是否已受理
     */
    Boolean cancel(Long runId);

    /**
     * 回收「状态为运行中、但本进程没有在执行」的批次
     * <p>
     * 进程重启会让 running 记录永久残留，而触发入口又按 running 拦截，
     * 结果是该数据集再也无法评测。应用启动时调用一次即可自愈。
     *
     * @return 回收数量
     */
    int recoverInterrupted();

}
