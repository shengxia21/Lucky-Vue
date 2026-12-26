package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.cache.AiCacheInvalidator;
import com.lucky.ai.domain.AiAgent;
import com.lucky.ai.domain.bo.AiAgentBo;
import com.lucky.ai.domain.vo.AiAgentVo;
import com.lucky.ai.mapper.AiAgentMapper;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.service.IAiAgentService;
import com.lucky.ai.support.ResourceGrantChecker;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * AI 智能体配置服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiAgentServiceImpl implements IAiAgentService {

    private final AiAgentMapper agentMapper;
    private final AiCacheInvalidator cacheInvalidator;
    private final ResourceGrantChecker resourceGrantChecker;

    @Override
    public PageResult<AiAgentVo> queryPage(AiAgentBo bo, PageQuery pageQuery) {
        Page<AiAgentVo> page = agentMapper.selectPageAgentList(pageQuery.build(), bo);
        fillGranted(page.getRecords());
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiAgentVo> queryList() {
        return agentMapper.selectAgentList();
    }

    @Override
    public List<AiAgentVo> queryUsableList() {
        // 消费侧下拉：管理列表看全量是为了配置，使用列表必须按授权收窄
        List<AiAgentVo> list = agentMapper.selectAgentList();
        if (list.isEmpty()) {
            return list;
        }
        Set<Long> accessible = resourceGrantChecker.filterAccessible(
            ResourceGrantType.AGENT, list.stream().map(AiAgentVo::getAgentId).toList());
        return list.stream()
            .filter(vo -> accessible.contains(vo.getAgentId()))
            // 使用面只需要选择所需的信息，系统提示词与编排配置属于管理面，不下发
            .peek(this::stripManageFields)
            .toList();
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
        if (ok) {
            cacheInvalidator.invalidateAgent(bo.getAgentId());
        }
        return ok;
    }

    @Override
    public Boolean deleteByIds(Long[] agentIds) {
        boolean ok = agentMapper.deleteByIds(Arrays.asList(agentIds)) > 0;
        if (ok) {
            for (Long agentId : agentIds) {
                cacheInvalidator.invalidateAgent(agentId);
            }
        }
        return ok;
    }

    private void checkAgentCodeUnique(String code, Long excludeId) {
        if (agentMapper.countByAgentCode(code, excludeId) > 0) {
            throw new ServiceException("智能体编码已存在：" + code);
        }
    }

    /**
     * 标注当前账号能否使用
     * <p>
     * 管理列表按菜单权限看全量，资源授权只约束使用面，两者并行。
     * 授权结论随行返回，页面才能明确区分「我能配置，但没被授权使用」。
     */
    private void fillGranted(List<AiAgentVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Set<Long> granted = resourceGrantChecker.filterAccessible(
            ResourceGrantType.AGENT, list.stream().map(AiAgentVo::getAgentId).toList());
        list.forEach(vo -> vo.setGranted(granted.contains(vo.getAgentId())));
    }

    /**
     * 清空仅管理面需要的字段，避免使用接口泄露提示词与工具编排
     */
    private void stripManageFields(AiAgentVo vo) {
        vo.setSystemPrompt(null);
        vo.setModelId(null);
        vo.setScene(null);
        vo.setKbIds(null);
        vo.setToolIds(null);
        vo.setMcpServerIds(null);
        vo.setMaxSteps(null);
        vo.setRemark(null);
        vo.setCreateTime(null);
    }

}
