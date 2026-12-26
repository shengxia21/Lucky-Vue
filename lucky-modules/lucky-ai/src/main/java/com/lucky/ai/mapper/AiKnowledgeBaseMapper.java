package com.lucky.ai.mapper;

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.domain.bo.AiKnowledgeBaseBo;
import com.lucky.ai.domain.vo.AiKnowledgeBaseVo;
import com.lucky.ai.enums.KbScopeType;
import com.lucky.ai.support.KbVisibilityScope;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.LambdaQueryBuilder;
import com.lucky.common.mybatis.core.query.QueryBuilder;
import com.lucky.common.mybatis.helper.DataBaseHelper;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AI 知识库数据层
 * <p>
 * 可见范围条件集中在本层维护：知识库列表、下拉选择、RAG 检索、按ID读取共用同一段 SQL，
 * 避免"检索过滤了、列表没过滤"这类口径分裂。
 *
 * @author lucky
 */
public interface AiKnowledgeBaseMapper extends BaseMapperPlus<AiKnowledgeBase, AiKnowledgeBaseVo> {

    /**
     * 分页查询可见的知识库
     *
     * @param page  分页参数
     * @param bo    查询条件
     * @param scope 当前用户可见范围
     * @return 知识库分页数据
     */
    default Page<AiKnowledgeBaseVo> selectPageKbList(Page<AiKnowledgeBase> page, AiKnowledgeBaseBo bo, KbVisibilityScope scope) {
        return selectPageKbList(page, bo, scope, null);
    }

    /**
     * 分页查询可见的知识库，可限定资源ID范围
     * <p>
     * 资源授权页按「是否已配置授权」筛选时，先算出命中的知识库ID再交给分页查询，
     * 保证 total 与筛选条件一致。
     *
     * @param page     分页参数
     * @param bo       查询条件
     * @param scope    当前用户可见范围
     * @param limitIds 限定的知识库ID，为空时不限制
     * @return 知识库分页数据
     */
    default Page<AiKnowledgeBaseVo> selectPageKbList(Page<AiKnowledgeBase> page, AiKnowledgeBaseBo bo,
                                                     KbVisibilityScope scope, Collection<Long> limitIds) {
        LambdaQueryBuilder<AiKnowledgeBase> builder = QueryBuilder.lambda(AiKnowledgeBase.class)
            .likeIfText(AiKnowledgeBase::getKbName, bo.getKbName())
            .eqIfText(AiKnowledgeBase::getScopeType, bo.getScopeType())
            .eqIfText(AiKnowledgeBase::getStatus, bo.getStatus())
            .inIfNotEmpty(AiKnowledgeBase::getKbId, limitIds)
            .orderByDesc(AiKnowledgeBase::getCreateTime);
        applyVisibility(builder, scope);
        return this.selectVoPage(page, builder.build());
    }

    /**
     * 查询可见的启用知识库列表，用于下拉选择
     *
     * @param scope 当前用户可见范围
     * @return 知识库列表
     */
    default List<AiKnowledgeBaseVo> selectKbList(KbVisibilityScope scope) {
        LambdaQueryBuilder<AiKnowledgeBase> builder = QueryBuilder.lambda(AiKnowledgeBase.class)
            .eq(AiKnowledgeBase::getStatus, SystemConstants.NORMAL)
            .orderByDesc(AiKnowledgeBase::getCreateTime);
        applyVisibility(builder, scope);
        return this.selectVoList(builder.build());
    }

    /**
     * 查询可见的知识库实体，供 RAG 检索使用
     *
     * @param kbId  指定知识库，为空时返回全部可见知识库
     * @param scope 当前用户可见范围
     * @return 知识库实体列表
     */
    default List<AiKnowledgeBase> selectVisibleKbList(Long kbId, KbVisibilityScope scope) {
        LambdaQueryBuilder<AiKnowledgeBase> builder = QueryBuilder.lambda(AiKnowledgeBase.class)
            .eq(AiKnowledgeBase::getStatus, SystemConstants.NORMAL)
            .eqIfPresent(AiKnowledgeBase::getKbId, kbId)
            .orderByDesc(AiKnowledgeBase::getCreateTime);
        applyVisibility(builder, scope);
        return this.selectList(builder.build());
    }

    /**
     * 按ID查询可见的知识库，用于单条操作的权限校验
     *
     * @param kbId  知识库ID
     * @param scope 当前用户可见范围
     * @return 知识库实体，不可见或不存在时返回 null
     */
    default AiKnowledgeBase selectVisibleKbById(Long kbId, KbVisibilityScope scope) {
        LambdaQueryBuilder<AiKnowledgeBase> builder = QueryBuilder.lambda(AiKnowledgeBase.class)
            .eq(AiKnowledgeBase::getKbId, kbId);
        applyVisibility(builder, scope);
        return this.selectOne(builder.build());
    }

    /**
     * 按ID查询可见的知识库视图，用于详情展示
     *
     * @param kbId  知识库ID
     * @param scope 当前用户可见范围
     * @return 知识库视图，不可见或不存在时返回 null
     */
    default AiKnowledgeBaseVo selectVisibleKbVoById(Long kbId, KbVisibilityScope scope) {
        LambdaQueryBuilder<AiKnowledgeBase> builder = QueryBuilder.lambda(AiKnowledgeBase.class)
            .eq(AiKnowledgeBase::getKbId, kbId);
        applyVisibility(builder, scope);
        return this.selectVoOne(builder.build());
    }

    /**
     * 按ID批量查询可见的知识库，用于批量删除前的权限校验
     *
     * @param kbIds 知识库ID集合
     * @param scope 当前用户可见范围
     * @return 可见的知识库实体列表
     */
    default List<AiKnowledgeBase> selectVisibleKbByIds(Collection<Long> kbIds, KbVisibilityScope scope) {
        if (CollUtil.isEmpty(kbIds)) {
            return List.of();
        }
        LambdaQueryBuilder<AiKnowledgeBase> builder = QueryBuilder.lambda(AiKnowledgeBase.class)
            .in(AiKnowledgeBase::getKbId, kbIds);
        applyVisibility(builder, scope);
        return this.selectList(builder.build());
    }

    /**
     * 按ID批量查询启用且可见的知识库，供智能体绑定多知识库检索使用
     * <p>
     * 与单库检索口径一致：只返回启用状态的知识库，停用知识库不参与检索。
     *
     * @param kbIds 知识库ID集合
     * @param scope 当前用户可见范围
     * @return 启用且可见的知识库实体列表
     */
    default List<AiKnowledgeBase> selectEnabledVisibleKbByIds(Collection<Long> kbIds, KbVisibilityScope scope) {
        if (CollUtil.isEmpty(kbIds)) {
            return List.of();
        }
        LambdaQueryBuilder<AiKnowledgeBase> builder = QueryBuilder.lambda(AiKnowledgeBase.class)
            .eq(AiKnowledgeBase::getStatus, SystemConstants.NORMAL)
            .in(AiKnowledgeBase::getKbId, kbIds)
            .orderByDesc(AiKnowledgeBase::getCreateTime);
        applyVisibility(builder, scope);
        return this.selectList(builder.build());
    }

    /**
     * 统计使用指定向量模型的知识库数量
     *
     * @param embeddingModelId 向量模型ID
     * @return 知识库数量
     */
    default long countByEmbeddingModelId(Long embeddingModelId) {
        return this.selectCount(QueryBuilder.lambda(AiKnowledgeBase.class)
            .eq(AiKnowledgeBase::getEmbeddingModelId, embeddingModelId)
            .build());
    }

    /**
     * 查询知识库ID与名称映射，用于检索结果回填来源
     *
     * @param kbIds 知识库ID集合
     * @return 知识库名称映射
     */
    default Map<Long, String> selectKbNameMap(Collection<Long> kbIds) {
        if (CollUtil.isEmpty(kbIds)) {
            return Map.of();
        }
        return this.selectList(QueryBuilder.lambda(AiKnowledgeBase.class)
                .select(AiKnowledgeBase::getKbId, AiKnowledgeBase::getKbName)
                .in(AiKnowledgeBase::getKbId, kbIds)
                .build())
            .stream()
            .collect(Collectors.toMap(AiKnowledgeBase::getKbId, AiKnowledgeBase::getKbName, (a, b) -> a));
    }

    /**
     * 追加可见范围条件
     * <p>
     * 规则：全员可见 ／ 本人创建 ／ 指定部门且当前用户部门命中 {@code dept_ids}（逗号分隔多值）。
     * 超管不加条件；未登录用户直接置为不可见，避免内部调用误放行。
     *
     * @param builder 查询构造器
     * @param scope   当前用户可见范围
     */
    private void applyVisibility(LambdaQueryBuilder<AiKnowledgeBase> builder, KbVisibilityScope scope) {
        if (scope.superAdmin()) {
            return;
        }
        builder.and(w -> {
            if (scope.userId() == null) {
                w.apply("1 = 0");
                return;
            }
            w.eq(AiKnowledgeBase::getScopeType, KbScopeType.ALL.getCode())
                .or().eq(AiKnowledgeBase::getCreateBy, scope.userId());
            if (scope.deptId() != null) {
                w.or(x -> x.eq(AiKnowledgeBase::getScopeType, KbScopeType.DEPT.getCode())
                    .apply(DataBaseHelper.findInSet(scope.deptId(), "dept_ids")));
            }
        });
    }

}
