package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiToolBo;
import com.lucky.ai.domain.vo.AiToolVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

import java.util.List;

/**
 * AI 工具服务
 *
 * @author lucky
 */
public interface IAiToolService {

    /**
     * 分页查询工具列表
     *
     * @param bo        查询条件：名称与编码模糊、风险等级与状态精确
     * @param pageQuery 分页参数
     * @return 工具分页数据
     */
    PageResult<AiToolVo> queryPage(AiToolBo bo, PageQuery pageQuery);

    /**
     * 查询启用中的工具列表，用于智能体配置页下拉选择
     *
     * @return 工具列表
     */
    List<AiToolVo> queryList();

    /**
     * 查询工具详情
     *
     * @param toolId 工具ID
     * @return 工具信息，不存在时返回 null
     */
    AiToolVo queryById(Long toolId);

    /**
     * 新增工具
     * <p>
     * 编码即模型可见的函数名，需全局唯一。
     *
     * @param bo 工具配置
     * @return 是否成功
     */
    Boolean insert(AiToolBo bo);

    /**
     * 修改工具
     * <p>
     * 工具可能被多个智能体引用，因此失效全部智能体缓存。
     *
     * @param bo 工具配置
     * @return 是否成功
     */
    Boolean update(AiToolBo bo);

    /**
     * 批量删除工具，失效全部智能体缓存
     *
     * @param toolIds 工具ID数组
     * @return 是否成功
     */
    Boolean deleteByIds(Long[] toolIds);

}
