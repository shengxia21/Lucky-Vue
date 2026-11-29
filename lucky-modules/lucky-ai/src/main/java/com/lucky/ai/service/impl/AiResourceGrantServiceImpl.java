package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.agent.AgentRuntime;
import com.lucky.ai.domain.AiResourceGrant;
import com.lucky.ai.domain.bo.AiResourceGrantBo;
import com.lucky.ai.domain.bo.AiResourceGrantSaveBo;
import com.lucky.ai.domain.vo.AiResourceGrantVo;
import com.lucky.ai.enums.GrantSubjectType;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiResourceGrantMapper;
import com.lucky.ai.service.IAiResourceGrantService;
import com.lucky.ai.support.ResourceGrantChecker;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * AI 资源授权服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class AiResourceGrantServiceImpl implements IAiResourceGrantService {

    private final AiResourceGrantMapper grantMapper;
    private final ResourceGrantChecker resourceGrantChecker;
    private final AgentRuntime agentRuntime;

    @Override
    public PageResult<AiResourceGrantVo> queryPage(AiResourceGrantBo bo, PageQuery pageQuery) {
        Page<AiResourceGrantVo> page = grantMapper.selectPageGrantList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiResourceGrantVo> queryByResource(String resourceType, Long resourceId) {
        ResourceGrantType type = ResourceGrantType.of(resourceType);
        return grantMapper.selectGrantListByResource(type, resourceId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean saveGrants(AiResourceGrantSaveBo bo) {
        ResourceGrantType type = ResourceGrantType.of(bo.getResourceType());
        Long resourceId = bo.getResourceId();
        if (resourceId == null) {
            throw new ServiceException("资源ID不能为空");
        }

        // 覆盖式保存：先清空该资源的全部授权再写入。
        // 不能只清角色不清用户，否则页面不展示用户时会把人悄悄清掉。
        grantMapper.deleteByResourceAndSubject(type, resourceId, GrantSubjectType.ROLE);
        grantMapper.deleteByResourceAndSubject(type, resourceId, GrantSubjectType.USER);

        List<AiResourceGrant> grants = new ArrayList<>();
        collect(grants, type, resourceId, GrantSubjectType.ROLE, bo.getRoleIds());
        collect(grants, type, resourceId, GrantSubjectType.USER, bo.getUserIds());
        grants.forEach(grantMapper::insert);

        // 同一请求内改完再读时，不能读到改之前的快照
        resourceGrantChecker.evictCache();
        // 智能体装配时会把模型解析结果一起缓存，模型授权变了必须让装配缓存失效，
        // 否则要等到重启或改智能体配置才生效
        if (type == ResourceGrantType.MODEL) {
            agentRuntime.invalidateAll();
        }
        log.info("保存资源授权 type={} resourceId={} 角色={} 用户={}",
            type.getCode(), resourceId, bo.getRoleIds(), bo.getUserIds());
        return true;
    }

    @Override
    public Boolean deleteByIds(Long[] grantIds) {
        boolean removed = grantMapper.deleteByIds(Arrays.asList(grantIds)) > 0;
        if (removed) {
            resourceGrantChecker.evictCache();
        }
        return removed;
    }

    /**
     * 把指定类型的授权对象追加到待写入列表，重复ID只保留一个
     */
    private void collect(List<AiResourceGrant> grants, ResourceGrantType type, Long resourceId,
                         GrantSubjectType subjectType, List<Long> subjectIds) {
        if (subjectIds == null || subjectIds.isEmpty()) {
            return;
        }
        subjectIds.stream()
            .filter(Objects::nonNull)
            .distinct()
            .forEach(subjectId -> {
                AiResourceGrant grant = new AiResourceGrant();
                grant.setResourceType(type.getCode());
                grant.setResourceId(resourceId);
                grant.setSubjectType(subjectType.getCode());
                grant.setSubjectId(subjectId);
                grant.setStatus(SystemConstants.NORMAL);
                grants.add(grant);
            });
    }

}
