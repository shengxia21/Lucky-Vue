package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiModelRouteBo;
import com.lucky.ai.domain.vo.AiModelRouteVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

import java.util.List;

/**
 * AI 模型路由服务
 *
 * @author lucky
 */
public interface IAiModelRouteService {

    /**
     * 分页查询路由
     *
     * @param bo        查询条件
     * @param pageQuery 分页参数
     * @return 路由分页结果
     */
    PageResult<AiModelRouteVo> queryPage(AiModelRouteBo bo, PageQuery pageQuery);

    /**
     * 查询启用状态的路由，用于对话页场景切换
     *
     * @return 路由列表
     */
    List<AiModelRouteVo> queryList();

    /**
     * 新增路由，场景标识不可重复
     *
     * @param bo 路由信息
     * @return 是否成功
     */
    Boolean insert(AiModelRouteBo bo);

    /**
     * 修改路由，场景标识不可重复
     *
     * @param bo 路由信息
     * @return 是否成功
     */
    Boolean update(AiModelRouteBo bo);

    /**
     * 批量删除路由
     *
     * @param routeIds 路由ID数组
     * @return 是否成功
     */
    Boolean deleteByIds(Long[] routeIds);

}
