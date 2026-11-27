package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiResourceGrant;
import com.lucky.ai.domain.bo.AiResourceGrantBo;
import com.lucky.ai.domain.vo.AiResourceGrantVo;
import com.lucky.ai.enums.GrantSubjectType;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiResourceGrantMapper;
import com.lucky.ai.service.IAiResourceGrantService;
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
    public Boolean saveRoleGrants(String resourceType, Long resourceId, List<Long> roleIds) {
        ResourceGrantType type = ResourceGrantType.of(resourceType);
        if (resourceId == null) {
            throw new ServiceException("资源ID不能为空");
        }
        // 覆盖式保存：先清空该资源的角色授权再写入，避免前端还要算增量
        grantMapper.deleteByResourceAndSubject(type, resourceId, GrantSubjectType.ROLE);

        if (roleIds == null || roleIds.isEmpty()) {
            log.info("清空角色授权 type={} resourceId={}", type.getCode(), resourceId);
            return true;
        }
        List<AiResourceGrant> grants = new ArrayList<>(roleIds.size());
        for (Long roleId : roleIds) {
            if (roleId == null) {
                continue;
            }
            AiResourceGrant grant = new AiResourceGrant();
            grant.setResourceType(type.getCode());
            grant.setResourceId(resourceId);
            grant.setSubjectType(GrantSubjectType.ROLE.getCode());
            grant.setSubjectId(roleId);
            grant.setStatus(SystemConstants.NORMAL);
            grants.add(grant);
        }
        grants.forEach(grantMapper::insert);
        return true;
    }

    @Override
    public Boolean deleteByIds(Long[] grantIds) {
        return grantMapper.deleteByIds(Arrays.asList(grantIds)) > 0;
    }

}
