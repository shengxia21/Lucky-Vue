package com.lucky.ai.mapper;

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiResourceGrant;
import com.lucky.ai.domain.bo.AiResourceGrantBo;
import com.lucky.ai.domain.vo.AiResourceGrantVo;
import com.lucky.ai.enums.GrantSubjectType;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.util.Collection;
import java.util.List;

/**
 * AI 资源授权数据层
 * <p>
 * 授权判定与授权维护共用这里的查询：列表、单资源判定、批量过滤都走「启用中的授权」这一口径，
 * 避免出现「判定过滤了、列表没过滤」的差异。
 *
 * @author lucky
 */
public interface AiResourceGrantMapper extends BaseMapperPlus<AiResourceGrant, AiResourceGrantVo> {

    /**
     * 分页查询授权列表
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return 授权分页数据
     */
    default Page<AiResourceGrantVo> selectPageGrantList(Page<AiResourceGrant> page, AiResourceGrantBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiResourceGrant.class)
            .eqIfText(AiResourceGrant::getResourceType, bo.getResourceType())
            .eqIfPresent(AiResourceGrant::getResourceId, bo.getResourceId())
            .eqIfText(AiResourceGrant::getSubjectType, bo.getSubjectType())
            .orderByDesc(AiResourceGrant::getCreateTime)
            .build());
    }

    /**
     * 查询某资源启用中的授权视图，用于授权配置面板回显
     *
     * @param type       资源类型
     * @param resourceId 资源ID
     * @return 授权视图列表，未配置时返回空集合
     */
    default List<AiResourceGrantVo> selectGrantListByResource(ResourceGrantType type, Long resourceId) {
        return this.selectVoList(QueryBuilder.lambda(AiResourceGrant.class)
            .eq(AiResourceGrant::getResourceType, type.getCode())
            .eq(AiResourceGrant::getResourceId, resourceId)
            .eq(AiResourceGrant::getStatus, SystemConstants.NORMAL)
            .build());
    }

    /**
     * 查询某类型下的全部启用授权，用于资源列表一次性回填「分配给了谁」
     * <p>
     * 按类型一次取完，前端与本类型的资源列表做一次内存关联即可，
     * 不需要逐个资源查询授权，避免列表页 N 次请求。
     *
     * @param type 资源类型
     * @return 授权视图列表，未配置时返回空集合
     */
    default List<AiResourceGrantVo> selectGrantListByType(ResourceGrantType type) {
        return this.selectVoList(QueryBuilder.lambda(AiResourceGrant.class)
            .eq(AiResourceGrant::getResourceType, type.getCode())
            .eq(AiResourceGrant::getStatus, SystemConstants.NORMAL)
            .orderByAsc(AiResourceGrant::getResourceId)
            .build());
    }

    /**
     * 查询某资源启用中的授权实体，供单条授权判定使用
     *
     * @param type       资源类型
     * @param resourceId 资源ID
     * @return 授权实体列表，未配置时返回空集合
     */
    default List<AiResourceGrant> selectEnabledByResource(ResourceGrantType type, Long resourceId) {
        return this.selectList(QueryBuilder.lambda(AiResourceGrant.class)
            .eq(AiResourceGrant::getResourceType, type.getCode())
            .eq(AiResourceGrant::getResourceId, resourceId)
            .eq(AiResourceGrant::getStatus, SystemConstants.NORMAL)
            .build());
    }

    /**
     * 批量查询多个资源启用中的授权实体，供列表场景一次筛完
     *
     * @param type        资源类型
     * @param resourceIds 资源ID集合
     * @return 授权实体列表，未传资源ID时返回空集合
     */
    default List<AiResourceGrant> selectEnabledByResourceIds(ResourceGrantType type, Collection<Long> resourceIds) {
        if (CollUtil.isEmpty(resourceIds)) {
            return List.of();
        }
        return this.selectList(QueryBuilder.lambda(AiResourceGrant.class)
            .eq(AiResourceGrant::getResourceType, type.getCode())
            .in(AiResourceGrant::getResourceId, resourceIds)
            .eq(AiResourceGrant::getStatus, SystemConstants.NORMAL)
            .build());
    }

    /**
     * 按资源与授权对象类型删除授权，用于覆盖式保存前的清理
     *
     * @param type        资源类型
     * @param resourceId  资源ID
     * @param subjectType 授权对象类型
     * @return 删除条数
     */
    default int deleteByResourceAndSubject(ResourceGrantType type, Long resourceId, GrantSubjectType subjectType) {
        return this.delete(QueryBuilder.lambda(AiResourceGrant.class)
            .eq(AiResourceGrant::getResourceType, type.getCode())
            .eq(AiResourceGrant::getResourceId, resourceId)
            .eq(AiResourceGrant::getSubjectType, subjectType.getCode())
            .build());
    }

}
