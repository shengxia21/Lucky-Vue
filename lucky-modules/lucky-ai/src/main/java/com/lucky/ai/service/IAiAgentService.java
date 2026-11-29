package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiAgentBo;
import com.lucky.ai.domain.vo.AiAgentVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

import java.util.List;

/**
 * AI 智能体配置服务
 * <p>
 * 只负责智能体本身的配置管理，工具与 MCP 服务分别由 {@link IAiToolService}、
 * {@link IAiMcpServerService} 维护。变更后失效运行时缓存，避免"改了配置但不生效"。
 *
 * @author lucky
 */
public interface IAiAgentService {

    /**
     * 分页查询智能体列表
     *
     * @param bo        查询条件：名称模糊、编码精确、状态精确
     * @param pageQuery 分页参数
     * @return 智能体分页数据
     */
    PageResult<AiAgentVo> queryPage(AiAgentBo bo, PageQuery pageQuery);

    /**
     * 查询启用中的智能体列表，用于对话页下拉选择
     *
     * @return 智能体列表
     */
    List<AiAgentVo> queryList();

    /**
     * 查询当前用户可使用的智能体，用于对话、评测等消费侧下拉
     * <p>
     * 与 {@link #queryList()} 的区别：管理列表看全量是为了能配置授权，
     * 使用列表必须按资源授权收窄，否则用户能选中却用不了。
     *
     * @return 可使用的智能体列表
     */
    List<AiAgentVo> queryUsableList();

    /**
     * 查询智能体详情
     *
     * @param agentId 智能体ID
     * @return 智能体信息，不存在时返回 null
     */
    AiAgentVo queryById(Long agentId);

    /**
     * 新增智能体
     * <p>
     * 编码需全局唯一，重复时抛出业务异常。
     *
     * @param bo 智能体配置
     * @return 是否成功
     */
    Boolean insert(AiAgentBo bo);

    /**
     * 修改智能体
     * <p>
     * 保存成功后失效该智能体的运行时缓存，下次对话按新配置重新装配。
     *
     * @param bo 智能体配置
     * @return 是否成功
     */
    Boolean update(AiAgentBo bo);

    /**
     * 批量删除智能体
     *
     * @param agentIds 智能体ID数组
     * @return 是否成功
     */
    Boolean deleteByIds(Long[] agentIds);

}
