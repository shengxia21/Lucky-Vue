package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiMcpServerBo;
import com.lucky.ai.domain.vo.AiMcpServerVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;
import dev.langchain4j.agent.tool.ToolSpecification;

import java.util.List;

/**
 * AI MCP 服务管理
 *
 * @author lucky
 */
public interface IAiMcpServerService {

    /**
     * 分页查询 MCP 服务列表
     *
     * @param bo        查询条件：名称模糊、状态精确
     * @param pageQuery 分页参数
     * @return MCP 服务分页数据
     */
    PageResult<AiMcpServerVo> queryPage(AiMcpServerBo bo, PageQuery pageQuery);

    /**
     * 查询启用中的 MCP 服务列表，用于智能体配置页下拉选择
     *
     * @return MCP 服务列表
     */
    List<AiMcpServerVo> queryList();

    /**
     * 新增 MCP 服务
     *
     * @param bo MCP 服务配置
     * @return 是否成功
     */
    Boolean insert(AiMcpServerBo bo);

    /**
     * 修改 MCP 服务
     * <p>
     * 连接参数可能已变化，保存后关闭旧连接并失效全部智能体缓存。
     *
     * @param bo MCP 服务配置
     * @return 是否成功
     */
    Boolean update(AiMcpServerBo bo);

    /**
     * 批量删除 MCP 服务，同时关闭连接并失效全部智能体缓存
     *
     * @param serverIds 服务ID数组
     * @return 是否成功
     */
    Boolean deleteByIds(Long[] serverIds);

    /**
     * 预览某个 MCP 服务提供的工具
     *
     * @param serverId 服务ID
     * @return 工具规格列表
     */
    List<ToolSpecification> listTools(Long serverId);

}
