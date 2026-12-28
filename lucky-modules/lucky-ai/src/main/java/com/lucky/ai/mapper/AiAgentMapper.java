package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiAgent;
import com.lucky.ai.domain.bo.AiAgentBo;
import com.lucky.ai.domain.vo.AiAgentVo;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.util.Collection;
import java.util.List;

/**
 * AI 智能体数据层
 *
 * @author lucky
 */
public interface AiAgentMapper extends BaseMapperPlus<AiAgent, AiAgentVo> {

    /**
     * 分页查询智能体列表
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return 智能体分页数据
     */
    default Page<AiAgentVo> selectPageAgentList(Page<AiAgent> page, AiAgentBo bo) {
        return selectPageAgentList(page, bo, null);
    }

    /**
     * 分页查询智能体列表，可限定资源ID范围
     * <p>
     * 资源授权页需要按「是否已配置授权」筛选，先算出命中的资源ID再交给分页查询，
     * 保证 total 与筛选条件一致，而不是先分页再在内存里过滤。
     *
     * @param page     分页参数
     * @param bo       查询条件
     * @param limitIds 限定的智能体ID，为空时不限制
     * @return 智能体分页数据
     */
    default Page<AiAgentVo> selectPageAgentList(Page<AiAgent> page, AiAgentBo bo, Collection<Long> limitIds) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiAgent.class)
            .likeIfText(AiAgent::getAgentName, bo.getAgentName())
            .likeIfText(AiAgent::getAgentCode, bo.getAgentCode())
            .likeIfText(AiAgent::getScene, bo.getScene())
            .eqIfText(AiAgent::getStatus, bo.getStatus())
            .inIfNotEmpty(AiAgent::getAgentId, limitIds)
            .orderByDesc(AiAgent::getCreateTime)
            .build());
    }

    /**
     * 查询启用中的智能体列表，用于对话页下拉选择
     *
     * @return 智能体列表
     */
    default List<AiAgentVo> selectAgentList() {
        return this.selectVoList(QueryBuilder.lambda(AiAgent.class)
            .eq(AiAgent::getStatus, SystemConstants.NORMAL)
            .orderByDesc(AiAgent::getCreateTime)
            .build());
    }

    /**
     * 按编码查询智能体，用于对话入口按编码寻址
     *
     * @param agentCode 智能体编码
     * @return 智能体实体，不存在时返回 null
     */
    default AiAgent selectByAgentCode(String agentCode) {
        return this.selectOne(QueryBuilder.lambda(AiAgent.class)
            .eq(AiAgent::getAgentCode, agentCode)
            .last("limit 1")
            .build());
    }

    /**
     * 统计智能体编码占用数量
     *
     * @param agentCode 智能体编码
     * @param excludeId 需排除的智能体ID，新增时传 null
     * @return 占用数量
     */
    default long countByAgentCode(String agentCode, Long excludeId) {
        return this.selectCount(QueryBuilder.lambda(AiAgent.class)
            .eq(AiAgent::getAgentCode, agentCode)
            .ne(excludeId != null, AiAgent::getAgentId, excludeId)
            .build());
    }

    /**
     * 统计绑定了指定模型的智能体数量
     *
     * @param modelId 模型ID
     * @return 智能体数量
     */
    default long countByModelId(Long modelId) {
        return this.selectCount(QueryBuilder.lambda(AiAgent.class)
            .eq(AiAgent::getModelId, modelId)
            .build());
    }

}
