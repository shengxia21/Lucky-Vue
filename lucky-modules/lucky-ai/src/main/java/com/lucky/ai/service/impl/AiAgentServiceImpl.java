package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.agent.AgentRuntime;
import com.lucky.ai.agent.mcp.McpClientManager;
import com.lucky.ai.domain.AiAgent;
import com.lucky.ai.domain.AiMcpServer;
import com.lucky.ai.domain.AiTool;
import com.lucky.ai.domain.bo.AiAgentBo;
import com.lucky.ai.domain.bo.AiMcpServerBo;
import com.lucky.ai.domain.bo.AiToolBo;
import com.lucky.ai.domain.vo.AiAgentVo;
import com.lucky.ai.domain.vo.AiMcpServerVo;
import com.lucky.ai.domain.vo.AiToolVo;
import com.lucky.ai.mapper.AiAgentMapper;
import com.lucky.ai.mapper.AiMcpServerMapper;
import com.lucky.ai.mapper.AiToolMapper;
import com.lucky.ai.service.IAiAgentService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import dev.langchain4j.agent.tool.ToolSpecification;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

/**
 * AI 智能体配置服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class AiAgentServiceImpl implements IAiAgentService {

    private final AiAgentMapper agentMapper;
    private final AiToolMapper toolMapper;
    private final AiMcpServerMapper mcpServerMapper;
    private final AgentRuntime agentRuntime;
    private final McpClientManager mcpClientManager;

    // ------------------------------------------------------------------ 智能体

    @Override
    public PageResult<AiAgentVo> queryAgentPage(AiAgentBo bo, PageQuery pageQuery) {
        Page<AiAgentVo> page = agentMapper.selectPageAgentList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiAgentVo> queryAgentList() {
        return agentMapper.selectAgentList();
    }

    @Override
    public AiAgentVo queryAgentById(Long agentId) {
        return agentMapper.selectVoById(agentId);
    }

    @Override
    public Boolean insertAgent(AiAgentBo bo) {
        checkAgentCodeUnique(bo.getAgentCode(), null);
        AiAgent entity = MapstructUtils.convert(bo, AiAgent.class);
        return agentMapper.insert(entity) > 0;
    }

    @Override
    public Boolean updateAgent(AiAgentBo bo) {
        checkAgentCodeUnique(bo.getAgentCode(), bo.getAgentId());
        AiAgent entity = MapstructUtils.convert(bo, AiAgent.class);
        boolean ok = agentMapper.updateById(entity) > 0;
        agentRuntime.invalidate(bo.getAgentId());
        return ok;
    }

    @Override
    public Boolean deleteAgentByIds(Long[] agentIds) {
        boolean ok = agentMapper.deleteByIds(Arrays.asList(agentIds)) > 0;
        for (Long agentId : agentIds) {
            agentRuntime.invalidate(agentId);
        }
        return ok;
    }

    // ------------------------------------------------------------------ 工具

    @Override
    public PageResult<AiToolVo> queryToolPage(AiToolBo bo, PageQuery pageQuery) {
        Page<AiToolVo> page = toolMapper.selectPageToolList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiToolVo> queryToolList() {
        return toolMapper.selectToolList();
    }

    @Override
    public AiToolVo queryToolById(Long toolId) {
        return toolMapper.selectVoById(toolId);
    }

    @Override
    public Boolean insertTool(AiToolBo bo) {
        checkToolCodeUnique(bo.getToolCode(), null);
        AiTool entity = MapstructUtils.convert(bo, AiTool.class);
        return toolMapper.insert(entity) > 0;
    }

    @Override
    public Boolean updateTool(AiToolBo bo) {
        checkToolCodeUnique(bo.getToolCode(), bo.getToolId());
        AiTool entity = MapstructUtils.convert(bo, AiTool.class);
        boolean ok = toolMapper.updateById(entity) > 0;
        agentRuntime.invalidateAll();
        return ok;
    }

    @Override
    public Boolean deleteToolByIds(Long[] toolIds) {
        boolean ok = toolMapper.deleteByIds(Arrays.asList(toolIds)) > 0;
        agentRuntime.invalidateAll();
        return ok;
    }

    // ------------------------------------------------------------------ MCP

    @Override
    public PageResult<AiMcpServerVo> queryMcpPage(AiMcpServerBo bo, PageQuery pageQuery) {
        Page<AiMcpServerVo> page = mcpServerMapper.selectPageMcpList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiMcpServerVo> queryMcpList() {
        return mcpServerMapper.selectMcpList();
    }

    @Override
    public Boolean insertMcp(AiMcpServerBo bo) {
        checkServerCodeUnique(bo.getServerCode(), null);
        AiMcpServer entity = MapstructUtils.convert(bo, AiMcpServer.class);
        return mcpServerMapper.insert(entity) > 0;
    }

    @Override
    public Boolean updateMcp(AiMcpServerBo bo) {
        checkServerCodeUnique(bo.getServerCode(), bo.getServerId());
        AiMcpServer entity = MapstructUtils.convert(bo, AiMcpServer.class);
        boolean ok = mcpServerMapper.updateById(entity) > 0;
        mcpClientManager.invalidate(bo.getServerId());
        agentRuntime.invalidateAll();
        return ok;
    }

    @Override
    public Boolean deleteMcpByIds(Long[] serverIds) {
        boolean ok = mcpServerMapper.deleteByIds(Arrays.asList(serverIds)) > 0;
        for (Long serverId : serverIds) {
            mcpClientManager.invalidate(serverId);
        }
        agentRuntime.invalidateAll();
        return ok;
    }

    @Override
    public List<ToolSpecification> listMcpTools(Long serverId) {
        try {
            return mcpClientManager.listTools(serverId);
        } catch (Exception e) {
            throw new ServiceException("MCP 服务连接失败：" + e.getMessage());
        }
    }

    // ------------------------------------------------------------------ 私有方法

    private void checkAgentCodeUnique(String code, Long excludeId) {
        if (agentMapper.countByAgentCode(code, excludeId) > 0) {
            throw new ServiceException("智能体编码已存在：" + code);
        }
    }

    private void checkToolCodeUnique(String code, Long excludeId) {
        if (toolMapper.countByToolCode(code, excludeId) > 0) {
            throw new ServiceException("工具编码已存在：" + code);
        }
    }

    private void checkServerCodeUnique(String code, Long excludeId) {
        if (mcpServerMapper.countByServerCode(code, excludeId) > 0) {
            throw new ServiceException("MCP 服务编码已存在：" + code);
        }
    }

}
