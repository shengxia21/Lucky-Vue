package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.agent.AgentRuntime;
import com.lucky.ai.domain.AiAgent;
import com.lucky.ai.domain.bo.AiAgentBo;
import com.lucky.ai.domain.vo.AiAgentVo;
import com.lucky.ai.mapper.AiAgentMapper;
import com.lucky.ai.service.IAiAgentService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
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
    private final AgentRuntime agentRuntime;

    @Override
    public PageResult<AiAgentVo> queryPage(AiAgentBo bo, PageQuery pageQuery) {
        Page<AiAgentVo> page = agentMapper.selectPageAgentList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiAgentVo> queryList() {
        return agentMapper.selectAgentList();
    }

    @Override
    public AiAgentVo queryById(Long agentId) {
        return agentMapper.selectVoById(agentId);
    }

    @Override
    public Boolean insert(AiAgentBo bo) {
        checkAgentCodeUnique(bo.getAgentCode(), null);
        AiAgent entity = MapstructUtils.convert(bo, AiAgent.class);
        return agentMapper.insert(entity) > 0;
    }

    @Override
    public Boolean update(AiAgentBo bo) {
        checkAgentCodeUnique(bo.getAgentCode(), bo.getAgentId());
        AiAgent entity = MapstructUtils.convert(bo, AiAgent.class);
        boolean ok = agentMapper.updateById(entity) > 0;
        agentRuntime.invalidate(bo.getAgentId());
        return ok;
    }

    @Override
    public Boolean deleteByIds(Long[] agentIds) {
        boolean ok = agentMapper.deleteByIds(Arrays.asList(agentIds)) > 0;
        for (Long agentId : agentIds) {
            agentRuntime.invalidate(agentId);
        }
        return ok;
    }

    private void checkAgentCodeUnique(String code, Long excludeId) {
        if (agentMapper.countByAgentCode(code, excludeId) > 0) {
            throw new ServiceException("智能体编码已存在：" + code);
        }
    }

}
