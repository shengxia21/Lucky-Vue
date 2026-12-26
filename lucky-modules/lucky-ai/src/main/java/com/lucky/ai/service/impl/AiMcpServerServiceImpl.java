package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.cache.AiCacheInvalidator;
import com.lucky.ai.agent.mcp.McpClientManager;
import com.lucky.ai.domain.AiMcpServer;
import com.lucky.ai.domain.bo.AiMcpServerBo;
import com.lucky.ai.domain.vo.AiMcpServerVo;
import com.lucky.ai.mapper.AiMcpServerMapper;
import com.lucky.ai.service.IAiMcpServerService;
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
 * AI MCP 服务管理实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiMcpServerServiceImpl implements IAiMcpServerService {

    private final AiMcpServerMapper mcpServerMapper;
    private final McpClientManager mcpClientManager;
    private final AiCacheInvalidator cacheInvalidator;

    @Override
    public PageResult<AiMcpServerVo> queryPage(AiMcpServerBo bo, PageQuery pageQuery) {
        Page<AiMcpServerVo> page = mcpServerMapper.selectPageMcpList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiMcpServerVo> queryList() {
        return mcpServerMapper.selectMcpList();
    }

    @Override
    public Boolean insert(AiMcpServerBo bo) {
        checkServerCodeUnique(bo.getServerCode(), null);
        AiMcpServer entity = MapstructUtils.convert(bo, AiMcpServer.class);
        return mcpServerMapper.insert(entity) > 0;
    }

    @Override
    public Boolean update(AiMcpServerBo bo) {
        checkServerCodeUnique(bo.getServerCode(), bo.getServerId());
        AiMcpServer entity = MapstructUtils.convert(bo, AiMcpServer.class);
        boolean ok = mcpServerMapper.updateById(entity) > 0;
        if (ok) {
            cacheInvalidator.invalidateMcp(bo.getServerId());
        }
        return ok;
    }

    @Override
    public Boolean deleteByIds(Long[] serverIds) {
        boolean ok = mcpServerMapper.deleteByIds(Arrays.asList(serverIds)) > 0;
        if (ok) {
            cacheInvalidator.invalidateMcp(serverIds);
        }
        return ok;
    }

    @Override
    public List<ToolSpecification> listTools(Long serverId) {
        try {
            return mcpClientManager.listTools(serverId);
        } catch (Exception e) {
            throw new ServiceException("MCP 服务连接失败：" + e.getMessage());
        }
    }

    private void checkServerCodeUnique(String code, Long excludeId) {
        if (mcpServerMapper.countByServerCode(code, excludeId) > 0) {
            throw new ServiceException("MCP 服务编码已存在：" + code);
        }
    }

}
