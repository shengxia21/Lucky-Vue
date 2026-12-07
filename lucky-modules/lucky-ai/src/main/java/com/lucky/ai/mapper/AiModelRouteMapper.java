package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiModelRoute;
import com.lucky.ai.domain.bo.AiModelRouteBo;
import com.lucky.ai.domain.vo.AiModelRouteVo;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.util.Collection;
import java.util.List;

/**
 * AI 模型路由数据层
 *
 * @author lucky
 */
public interface AiModelRouteMapper extends BaseMapperPlus<AiModelRoute, AiModelRouteVo> {

    /**
     * 分页查询路由列表
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return 路由分页数据
     */
    default Page<AiModelRouteVo> selectPageRouteList(Page<AiModelRoute> page, AiModelRouteBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiModelRoute.class)
            .likeIfText(AiModelRoute::getScene, bo.getScene())
            .likeIfText(AiModelRoute::getSceneName, bo.getSceneName())
            .eqIfText(AiModelRoute::getStatus, bo.getStatus())
            .orderByDesc(AiModelRoute::getCreateTime)
            .build());
    }

    /**
     * 查询启用中的路由列表
     *
     * @return 路由列表
     */
    default List<AiModelRouteVo> selectRouteList() {
        return this.selectVoList(QueryBuilder.lambda(AiModelRoute.class)
            .eq(AiModelRoute::getStatus, SystemConstants.NORMAL)
            .build());
    }

    /**
     * 按场景查询启用的路由
     *
     * @param scene 场景标识
     * @return 路由配置，未配置时返回 null
     */
    default AiModelRoute selectByScene(String scene) {
        return this.selectOne(QueryBuilder.lambda(AiModelRoute.class)
            .eq(AiModelRoute::getScene, scene)
            .eq(AiModelRoute::getStatus, SystemConstants.NORMAL)
            .last("limit 1")
            .build());
    }

    /**
     * 统计场景标识占用数量
     *
     * @param scene     场景标识
     * @param excludeId 需排除的路由ID，新增时传 null
     * @return 占用数量
     */
    default long countByScene(String scene, Long excludeId) {
        return this.selectCount(QueryBuilder.lambda(AiModelRoute.class)
            .eq(AiModelRoute::getScene, scene)
            .ne(excludeId != null, AiModelRoute::getRouteId, excludeId)
            .build());
    }

    /**
     * 统计以指定模型作为主模型的路由数量
     *
     * @param modelIds 模型ID集合
     * @return 路由数量
     */
    default long countByPrimaryModelIds(Collection<Long> modelIds) {
        return this.selectCount(QueryBuilder.lambda(AiModelRoute.class)
            .in(AiModelRoute::getPrimaryModelId, modelIds)
            .build());
    }

}
