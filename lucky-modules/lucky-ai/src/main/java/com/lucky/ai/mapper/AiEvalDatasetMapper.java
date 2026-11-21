package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiEvalDataset;
import com.lucky.ai.domain.bo.AiEvalDatasetBo;
import com.lucky.ai.domain.vo.AiEvalDatasetVo;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.util.List;

/**
 * AI 评测数据集数据层
 * <p>
 * 列表、下拉、用例数统计共用同一份查询条件，避免「列表筛了、下拉没筛」这类口径分裂。
 *
 * @author lucky
 */
public interface AiEvalDatasetMapper extends BaseMapperPlus<AiEvalDataset, AiEvalDatasetVo> {

    /**
     * 分页查询评测数据集
     *
     * @param page 分页参数
     * @param bo   查询条件，可按名称模糊、目标类型、状态过滤
     * @return 数据集分页数据
     */
    default Page<AiEvalDatasetVo> selectPageDatasetList(Page<AiEvalDataset> page, AiEvalDatasetBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiEvalDataset.class)
            .likeIfText(AiEvalDataset::getDatasetName, bo.getDatasetName())
            .eqIfText(AiEvalDataset::getTargetType, bo.getTargetType())
            .eqIfText(AiEvalDataset::getStatus, bo.getStatus())
            .orderByDesc(AiEvalDataset::getCreateTime)
            .build());
    }

    /**
     * 查询启用中的数据集列表，用于下拉选择
     *
     * @return 数据集列表
     */
    default List<AiEvalDatasetVo> selectEnabledDatasetList() {
        return this.selectVoList(QueryBuilder.lambda(AiEvalDataset.class)
            .eq(AiEvalDataset::getStatus, SystemConstants.NORMAL)
            .orderByDesc(AiEvalDataset::getCreateTime)
            .build());
    }

}
