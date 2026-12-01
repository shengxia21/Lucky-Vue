package com.lucky.ai.mapper;

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiEvalCase;
import com.lucky.ai.domain.bo.AiEvalCaseBo;
import com.lucky.ai.domain.vo.AiEvalCaseVo;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI 评测用例数据层
 *
 * @author lucky
 */
public interface AiEvalCaseMapper extends BaseMapperPlus<AiEvalCase, AiEvalCaseVo> {

    /**
     * 分页查询用例列表
     *
     * @param page 分页参数
     * @param bo   查询条件，可按数据集、问题模糊过滤
     * @return 用例分页数据
     */
    default Page<AiEvalCaseVo> selectPageCaseList(Page<AiEvalCase> page, AiEvalCaseBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiEvalCase.class)
            .eqIfPresent(AiEvalCase::getDatasetId, bo.getDatasetId())
            .likeIfText(AiEvalCase::getQuestion, bo.getQuestion())
            .orderByAsc(AiEvalCase::getSortOrder)
            .build());
    }

    /**
     * 查询数据集下启用中的用例，供评测执行按顺序逐条跑
     *
     * @param datasetId 数据集ID
     * @return 用例实体列表，无可用用例时返回空集合
     */
    default List<AiEvalCase> selectEnabledByDatasetId(Long datasetId) {
        return this.selectList(QueryBuilder.lambda(AiEvalCase.class)
            .eq(AiEvalCase::getDatasetId, datasetId)
            .eq(AiEvalCase::getStatus, SystemConstants.NORMAL)
            .orderByAsc(AiEvalCase::getSortOrder)
            .build());
    }

    /**
     * 统计数据集下启用中的用例数量，触发评测前用于校验数据集是否可跑
     *
     * @param datasetId 数据集ID
     * @return 用例数量
     */
    default long countEnabledByDatasetId(Long datasetId) {
        return this.selectCount(QueryBuilder.lambda(AiEvalCase.class)
            .eq(AiEvalCase::getDatasetId, datasetId)
            .eq(AiEvalCase::getStatus, SystemConstants.NORMAL)
            .build());
    }

    /**
     * 按数据集批量删除用例，数据集删除时级联清理
     *
     * @param datasetIds 数据集ID集合
     * @return 删除条数
     */
    default int deleteByDatasetIds(Collection<Long> datasetIds) {
        if (CollUtil.isEmpty(datasetIds)) {
            return 0;
        }
        return this.delete(QueryBuilder.lambda(AiEvalCase.class)
            .in(AiEvalCase::getDatasetId, datasetIds)
            .build());
    }

    /**
     * 统计各数据集的用例数量，用于列表页展示
     *
     * @param datasetIds 数据集ID集合
     * @return 数据集ID与用例数量的映射
     */
    default Map<Long, Integer> selectCaseCountMap(Collection<Long> datasetIds) {
        if (CollUtil.isEmpty(datasetIds)) {
            return Map.of();
        }
        List<Map<String, Object>> rows = this.selectMaps(QueryBuilder.lambda(AiEvalCase.class)
            .select(AiEvalCase::getDatasetId)
            .selectCountAll("case_count")
            .in(AiEvalCase::getDatasetId, datasetIds)
            .groupBy(AiEvalCase::getDatasetId)
            .build());
        Map<Long, Integer> countMap = new HashMap<>(rows.size());
        for (Map<String, Object> row : rows) {
            Object datasetId = row.get("dataset_id");
            Object count = row.get("case_count");
            if (datasetId instanceof Number id && count instanceof Number total) {
                countMap.put(id.longValue(), total.intValue());
            }
        }
        return countMap;
    }

}
