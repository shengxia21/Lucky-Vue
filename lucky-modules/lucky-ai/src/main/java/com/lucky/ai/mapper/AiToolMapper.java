package com.lucky.ai.mapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiTool;
import com.lucky.ai.domain.bo.AiToolBo;
import com.lucky.ai.domain.vo.AiToolVo;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.util.Collection;
import java.util.List;

/**
 * AI 工具数据层
 *
 * @author lucky
 */
public interface AiToolMapper extends BaseMapperPlus<AiTool, AiToolVo> {

    /**
     * 分页查询工具列表
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return 工具分页数据
     */
    default Page<AiToolVo> selectPageToolList(Page<AiTool> page, AiToolBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiTool.class)
            .likeIfText(AiTool::getToolName, bo.getToolName())
            .likeIfText(AiTool::getToolCode, bo.getToolCode())
            .eqIfText(AiTool::getToolType, bo.getToolType())
            .eqIfText(AiTool::getRiskLevel, bo.getRiskLevel())
            .eqIfText(AiTool::getStatus, bo.getStatus())
            .orderByDesc(AiTool::getCreateTime)
            .build());
    }

    /**
     * 查询启用中的工具列表，用于智能体配置页下拉选择
     *
     * @return 工具列表
     */
    default List<AiToolVo> selectToolList() {
        return this.selectVoList(QueryBuilder.lambda(AiTool.class)
            .eq(AiTool::getStatus, SystemConstants.NORMAL)
            .orderByDesc(AiTool::getCreateTime)
            .build());
    }

    /**
     * 按编码查询工具，审批执行时据此还原工具定义
     *
     * @param toolCode 工具编码
     * @return 工具实体，不存在时返回 null
     */
    default AiTool selectByToolCode(String toolCode) {
        return this.selectOne(QueryBuilder.lambda(AiTool.class)
            .eq(AiTool::getToolCode, toolCode)
            .last("limit 1")
            .build());
    }

    /**
     * 按ID批量查询启用中的工具，供运行时装配使用
     *
     * @param toolIds 工具ID集合
     * @return 工具实体列表
     */
    default List<AiTool> selectEnabledByIds(Collection<Long> toolIds) {
        return this.selectList(QueryBuilder.lambda(AiTool.class)
            .in(AiTool::getToolId, toolIds)
            .eq(AiTool::getStatus, SystemConstants.NORMAL)
            .build());
    }

    /**
     * 统计工具编码占用数量
     *
     * @param toolCode  工具编码
     * @param excludeId 需排除的工具ID，新增时传 null
     * @return 占用数量
     */
    default long countByToolCode(String toolCode, Long excludeId) {
        return this.selectCount(QueryBuilder.lambda(AiTool.class)
            .eq(AiTool::getToolCode, toolCode)
            .ne(excludeId != null, AiTool::getToolId, excludeId)
            .build());
    }

}
