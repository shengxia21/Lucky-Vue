package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiAgentBo;
import com.lucky.ai.domain.bo.AiMcpServerBo;
import com.lucky.ai.domain.bo.AiToolBo;
import com.lucky.ai.domain.vo.AiAgentVo;
import com.lucky.ai.domain.vo.AiMcpServerVo;
import com.lucky.ai.domain.vo.AiToolVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;
import dev.langchain4j.agent.tool.ToolSpecification;

import java.util.List;

/**
 * AI 智能体配置服务
 * <p>
 * 统一管理智能体、工具、MCP 服务三类配置。任何变更都会失效运行时缓存，
 * 避免"改了配置但不生效"这类最常见的线上问题。
 *
 * @author lucky
 */
public interface IAiAgentService {

    // ------------------------------------------------------------------ 智能体

    /**
     * 分页查询智能体列表
     *
     * @param bo        查询条件：名称模糊、编码精确、状态精确
     * @param pageQuery 分页参数
     * @return 智能体分页数据
     */
    PageResult<AiAgentVo> queryAgentPage(AiAgentBo bo, PageQuery pageQuery);

    /**
     * 查询启用中的智能体列表，用于对话页下拉选择
     *
     * @return 智能体列表
     */
    List<AiAgentVo> queryAgentList();

    /**
     * 查询智能体详情
     *
     * @param agentId 智能体ID
     * @return 智能体信息，不存在时返回 null
     */
    AiAgentVo queryAgentById(Long agentId);

    /**
     * 新增智能体
     * <p>
     * 编码需全局唯一，重复时抛出业务异常。
     *
     * @param bo 智能体配置
     * @return 是否成功
     */
    Boolean insertAgent(AiAgentBo bo);

    /**
     * 修改智能体
     * <p>
     * 保存成功后失效该智能体的运行时缓存，下次对话按新配置重新装配。
     *
     * @param bo 智能体配置
     * @return 是否成功
     */
    Boolean updateAgent(AiAgentBo bo);

    /**
     * 批量删除智能体
     *
     * @param agentIds 智能体ID数组
     * @return 是否成功
     */
    Boolean deleteAgentByIds(Long[] agentIds);

    // ------------------------------------------------------------------ 工具

    /**
     * 分页查询工具列表
     *
     * @param bo        查询条件：名称与编码模糊、风险等级与状态精确
     * @param pageQuery 分页参数
     * @return 工具分页数据
     */
    PageResult<AiToolVo> queryToolPage(AiToolBo bo, PageQuery pageQuery);

    /**
     * 查询启用中的工具列表，用于智能体配置页下拉选择
     *
     * @return 工具列表
     */
    List<AiToolVo> queryToolList();

    /**
     * 查询工具详情
     *
     * @param toolId 工具ID
     * @return 工具信息，不存在时返回 null
     */
    AiToolVo queryToolById(Long toolId);

    /**
     * 新增工具
     * <p>
     * 编码即模型可见的函数名，需全局唯一。
     *
     * @param bo 工具配置
     * @return 是否成功
     */
    Boolean insertTool(AiToolBo bo);

    /**
     * 修改工具
     * <p>
     * 工具可能被多个智能体引用，因此失效全部智能体缓存。
     *
     * @param bo 工具配置
     * @return 是否成功
     */
    Boolean updateTool(AiToolBo bo);

    /**
     * 批量删除工具
     *
     * @param toolIds 工具ID数组
     * @return 是否成功
     */
    Boolean deleteToolByIds(Long[] toolIds);

    // ------------------------------------------------------------------ MCP

    /**
     * 分页查询 MCP 服务列表
     *
     * @param bo        查询条件：名称模糊、状态精确
     * @param pageQuery 分页参数
     * @return MCP 服务分页数据
     */
    PageResult<AiMcpServerVo> queryMcpPage(AiMcpServerBo bo, PageQuery pageQuery);

    /**
     * 查询启用中的 MCP 服务列表，用于智能体配置页下拉选择
     *
     * @return MCP 服务列表
     */
    List<AiMcpServerVo> queryMcpList();

    /**
     * 新增 MCP 服务
     *
     * @param bo MCP 服务配置
     * @return 是否成功
     */
    Boolean insertMcp(AiMcpServerBo bo);

    /**
     * 修改 MCP 服务
     * <p>
     * 连接参数可能已变化，保存后关闭旧连接并失效全部智能体缓存。
     *
     * @param bo MCP 服务配置
     * @return 是否成功
     */
    Boolean updateMcp(AiMcpServerBo bo);

    /**
     * 批量删除 MCP 服务
     *
     * @param serverIds 服务ID数组
     * @return 是否成功
     */
    Boolean deleteMcpByIds(Long[] serverIds);

    /**
     * 预览某个 MCP 服务提供的工具
     *
     * @param serverId 服务ID
     * @return 工具规格列表
     */
    List<ToolSpecification> listMcpTools(Long serverId);

}
