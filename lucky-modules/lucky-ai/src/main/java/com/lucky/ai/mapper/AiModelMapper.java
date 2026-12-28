package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiModel;
import com.lucky.ai.domain.bo.AiModelBo;
import com.lucky.ai.domain.vo.AiModelVo;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AI 模型数据层
 *
 * @author lucky
 */
public interface AiModelMapper extends BaseMapperPlus<AiModel, AiModelVo> {

    /**
     * 分页查询模型列表
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return 模型分页数据
     */
    default Page<AiModelVo> selectPageModelList(Page<AiModel> page, AiModelBo bo) {
        return selectPageModelList(page, bo, null);
    }

    /**
     * 分页查询模型列表，可限定资源ID范围
     *
     * @param page     分页参数
     * @param bo       查询条件
     * @param limitIds 限定的模型ID，为空时不限制
     * @return 模型分页数据
     */
    default Page<AiModelVo> selectPageModelList(Page<AiModel> page, AiModelBo bo, Collection<Long> limitIds) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiModel.class)
            .likeIfText(AiModel::getModelName, bo.getModelName())
            .eqIfPresent(AiModel::getProviderId, bo.getProviderId())
            .eqIfText(AiModel::getModelType, bo.getModelType())
            .eqIfText(AiModel::getStatus, bo.getStatus())
            .inIfNotEmpty(AiModel::getModelId, limitIds)
            .orderByAsc(AiModel::getSortOrder)
            .build());
    }

    /**
     * 查询启用中的模型列表
     *
     * @param modelType 模型类型，为空时查询全部
     * @return 模型列表
     */
    default List<AiModelVo> selectModelList(String modelType) {
        return this.selectVoList(QueryBuilder.lambda(AiModel.class)
            .eq(AiModel::getStatus, SystemConstants.NORMAL)
            .eqIfText(AiModel::getModelType, modelType)
            .orderByAsc(AiModel::getSortOrder)
            .build());
    }

    /**
     * 查询启用中的模型实体，供向量表初始化等内部流程使用
     *
     * @param modelType 模型类型，为空时查询全部
     * @return 模型实体列表
     */
    default List<AiModel> selectEnabledModelList(String modelType) {
        return this.selectList(QueryBuilder.lambda(AiModel.class)
            .eq(AiModel::getStatus, SystemConstants.NORMAL)
            .eqIfText(AiModel::getModelType, modelType)
            .orderByAsc(AiModel::getSortOrder)
            .build());
    }

    /**
     * 统计指定厂商下的模型数量
     *
     * @param providerIds 厂商ID集合
     * @return 模型数量
     */
    default long countByProviderIds(Collection<Long> providerIds) {
        return this.selectCount(QueryBuilder.lambda(AiModel.class)
            .in(AiModel::getProviderId, providerIds)
            .build());
    }

    /**
     * 查询指定模型的ID与名称映射，用于列表回填名称
     * <p>
     * 按当前页出现的模型ID取名称，不做全表扫描。
     *
     * @param modelIds 模型ID集合
     * @return 模型名称映射，入参为空时返回空映射
     */
    default Map<Long, String> selectModelNameMap(Collection<Long> modelIds) {
        if (modelIds == null || modelIds.isEmpty()) {
            return Map.of();
        }
        return this.selectList(QueryBuilder.lambda(AiModel.class)
                .select(AiModel::getModelId, AiModel::getModelName)
                .in(AiModel::getModelId, modelIds)
                .build())
            .stream()
            .collect(Collectors.toMap(AiModel::getModelId, AiModel::getModelName, (a, b) -> a));
    }

}
