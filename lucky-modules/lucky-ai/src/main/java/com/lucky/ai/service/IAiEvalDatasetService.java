package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiEvalDatasetBo;
import com.lucky.ai.domain.vo.AiEvalDatasetVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

import java.util.List;

/**
 * AI 评测数据集服务 ai_eval_dataset
 * <p>
 * 数据集只描述「测什么」：绑定被测目标（智能体 / 知识库 / 场景）。
 * 用例与运行批次分别由 {@link IAiEvalCaseService}、{@link IAiEvalRunService} 维护。
 *
 * @author lucky
 */
public interface IAiEvalDatasetService {

    /**
     * 分页查询数据集
     *
     * @param bo        查询条件，可按名称、目标类型、状态过滤
     * @param pageQuery 分页参数
     * @return 数据集分页结果，含各数据集的用例数
     */
    PageResult<AiEvalDatasetVo> queryPage(AiEvalDatasetBo bo, PageQuery pageQuery);

    /**
     * 查询启用中的数据集，用于下拉选择
     *
     * @return 数据集列表，含各数据集的用例数
     */
    List<AiEvalDatasetVo> queryList();

    /**
     * 查询数据集详情
     *
     * @param datasetId 数据集ID
     * @return 数据集详情，不存在时返回 null
     */
    AiEvalDatasetVo queryById(Long datasetId);

    /**
     * 新增数据集
     * <p>
     * 目标类型必须是已知枚举值，否则执行阶段无法确定调用链路。
     *
     * @param bo 数据集信息
     * @return 是否成功
     */
    Boolean insert(AiEvalDatasetBo bo);

    /**
     * 修改数据集
     *
     * @param bo 数据集信息
     * @return 是否成功
     */
    Boolean update(AiEvalDatasetBo bo);

    /**
     * 批量删除数据集，级联删除其下全部用例
     * <p>
     * 历史批次与结果保留，便于回溯已删除数据集当时的评测结论。
     *
     * @param datasetIds 数据集ID数组
     * @return 是否成功
     */
    Boolean deleteByIds(Long[] datasetIds);

}
