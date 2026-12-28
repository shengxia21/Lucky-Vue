package com.lucky.ai.service.impl;

import java.util.function.Function;
import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.cache.AiCacheInvalidator;
import com.lucky.ai.domain.AiResourceGrant;
import com.lucky.ai.domain.bo.AiAgentBo;
import com.lucky.ai.domain.bo.AiKnowledgeBaseBo;
import com.lucky.ai.domain.bo.AiModelBo;
import com.lucky.ai.domain.bo.AiResourceGrantBo;
import com.lucky.ai.domain.bo.AiResourceGrantItemBo;
import com.lucky.ai.domain.bo.AiResourceGrantSaveBo;
import com.lucky.ai.domain.vo.AiAgentVo;
import com.lucky.ai.domain.vo.AiKnowledgeBaseVo;
import com.lucky.ai.domain.vo.AiModelVo;
import com.lucky.ai.domain.vo.AiResourceGrantExcludedVo;
import com.lucky.ai.domain.vo.AiResourceGrantItemVo;
import com.lucky.ai.domain.vo.AiResourceGrantVo;
import com.lucky.ai.enums.GrantSubjectType;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiAgentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.mapper.AiResourceGrantMapper;
import com.lucky.ai.service.IAiResourceGrantService;
import com.lucky.ai.context.KbVisibilityScope;
import com.lucky.ai.grant.ResourceGrantChecker;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * AI 资源授权服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiResourceGrantServiceImpl implements IAiResourceGrantService {

    /**
     * 「只看已限定」筛选开关的取值
     */
    private static final int RESTRICTED_YES = 1;

    private final AiResourceGrantMapper grantMapper;
    private final AiAgentMapper agentMapper;
    private final AiModelMapper modelMapper;
    private final AiKnowledgeBaseMapper knowledgeBaseMapper;
    private final ResourceGrantChecker resourceGrantChecker;
    private final AiCacheInvalidator cacheInvalidator;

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
    public PageResult<AiResourceGrantItemVo> queryResourcePage(AiResourceGrantItemBo bo) {
        ResourceGrantType type = ResourceGrantType.of(bo.getResourceType());

        // 一次取完该类型的授权，既用于「只看已限定」的候选集，也用于回填每一行的授权对象
        List<AiResourceGrantVo> grants = grantMapper.selectGrantListByType(type);
        Map<Long, List<Long>> roleMap = new HashMap<>();
        Map<Long, List<Long>> userMap = new HashMap<>();
        for (AiResourceGrantVo grant : grants) {
            Map<Long, List<Long>> target = GrantSubjectType.ROLE.is(grant.getSubjectType()) ? roleMap : userMap;
            target.computeIfAbsent(grant.getResourceId(), key -> new ArrayList<>()).add(grant.getSubjectId());
        }

        // 「只看已限定」必须在分页前收窄，否则 total 与筛选结果对不上
        Set<Long> limitIds = null;
        if (Integer.valueOf(RESTRICTED_YES).equals(bo.getRestricted())) {
            limitIds = new HashSet<>(roleMap.keySet());
            limitIds.addAll(userMap.keySet());
            if (limitIds.isEmpty()) {
                return PageResult.build(List.of(), 0);
            }
        }

        if (type == ResourceGrantType.AGENT) {
            AiAgentBo agentQuery = new AiAgentBo();
            agentQuery.setAgentName(bo.getResourceName());
            Page<AiAgentVo> page = agentMapper.selectPageAgentList(bo.build(), agentQuery, limitIds);
            return toItemPage(page, vo -> toItem(vo.getAgentId(), vo.getAgentName(), roleMap, userMap));
        }

        if (type == ResourceGrantType.KB) {
            AiKnowledgeBaseBo kbQuery = new AiKnowledgeBaseBo();
            kbQuery.setKbName(bo.getResourceName());
            Page<AiKnowledgeBaseVo> page = knowledgeBaseMapper.selectPageKbList(
                bo.build(), kbQuery, KbVisibilityScope.current(), limitIds);
            return toItemPage(page, vo -> toItem(vo.getKbId(), vo.getKbName(), roleMap, userMap));
        }

        AiModelBo modelQuery = new AiModelBo();
        modelQuery.setModelName(bo.getResourceName());
        Page<AiModelVo> page = modelMapper.selectPageModelList(bo.build(), modelQuery, limitIds);
        return toItemPage(page, vo -> toItem(vo.getModelId(), modelDisplayName(vo), roleMap, userMap));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean saveGrants(AiResourceGrantSaveBo bo) {
        ResourceGrantType type = ResourceGrantType.of(bo.getResourceType());
        Long resourceId = bo.getResourceId();
        if (resourceId == null) {
            throw new ServiceException("资源ID不能为空");
        }
        // 超管账号和它的角色在判定侧是直接放行的，给它们配授权不会产生任何效果，
        // 只会让人误以为它的权限来自这条记录
        if (containsSubject(bo.getRoleIds(), SystemConstants.SUPER_ADMIN_ROLE_ID)
            || containsSubject(bo.getUserIds(), SystemConstants.SUPER_ADMIN_USER_ID)) {
            throw new ServiceException("超级管理员默认拥有全部资源的权限，无需授权");
        }
        assertResourceExists(type, resourceId);

        // 覆盖式保存：先清空该资源的全部授权再写入。
        // 不能只清角色不清用户，否则页面不展示用户时会把人悄悄清掉。
        grantMapper.deleteByResourceAndSubject(type, resourceId, GrantSubjectType.ROLE);
        grantMapper.deleteByResourceAndSubject(type, resourceId, GrantSubjectType.USER);

        List<AiResourceGrant> grants = new ArrayList<>();
        collect(grants, type, resourceId, GrantSubjectType.ROLE, bo.getRoleIds());
        collect(grants, type, resourceId, GrantSubjectType.USER, bo.getUserIds());
        if (!grants.isEmpty()) {
            grantMapper.insertBatch(grants);
        }

        // 同一请求内改完再读时，不能读到改之前的快照
        resourceGrantChecker.evictCache();
        // 智能体装配时会把模型解析结果一起缓存，模型授权变了必须让装配缓存失效，
        // 否则要等到重启或改智能体配置才生效
        if (type == ResourceGrantType.MODEL) {
            cacheInvalidator.invalidateAgentRuntime();
        }
        log.info("保存资源授权 type={} resourceId={} 角色={} 用户={}",
            type.getCode(), resourceId, bo.getRoleIds(), bo.getUserIds());
        return true;
    }

    /**
     * 校验被授权资源真实存在，避免为已删除或写错的资源ID保存出一批永远匹配不到的授权
     */
    private void assertResourceExists(ResourceGrantType type, Long resourceId) {
        Object resource = switch (type) {
            case AGENT -> agentMapper.selectById(resourceId);
            case KB -> knowledgeBaseMapper.selectById(resourceId);
            case MODEL -> modelMapper.selectById(resourceId);
        };
        if (resource == null) {
            throw new ServiceException("被授权资源不存在：" + resourceId);
        }
    }

    /**
     * 把资源分页结果转换为授权项分页，三类资源的转换结构一致
     */
    private <T> PageResult<AiResourceGrantItemVo> toItemPage(Page<T> page,
                                                             Function<T, AiResourceGrantItemVo> converter) {
        return PageResult.build(page.getRecords().stream().map(converter).toList(), page.getTotal());
    }

    @Override
    public Boolean deleteByIds(Long[] grantIds) {
        boolean removed = grantMapper.deleteByIds(Arrays.asList(grantIds)) > 0;
        if (removed) {
            resourceGrantChecker.evictCache();
            // 删除的授权可能包含模型授权，智能体装配缓存统一失效
            cacheInvalidator.invalidateAgentRuntime();
        }
        return removed;
    }

    @Override
    public AiResourceGrantExcludedVo queryExcludedSubjects() {
        AiResourceGrantExcludedVo vo = new AiResourceGrantExcludedVo();
        vo.setRoleIds(List.of(SystemConstants.SUPER_ADMIN_ROLE_ID));
        vo.setUserIds(List.of(SystemConstants.SUPER_ADMIN_USER_ID));
        return vo;
    }

    /**
     * 授权对象里是否包含指定对象
     */
    private boolean containsSubject(List<Long> subjectIds, Long subjectId) {
        return subjectIds != null && subjectIds.contains(subjectId);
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

    /**
     * 模型显示名带上模型标识，避免同名模型分不清
     */
    private String modelDisplayName(AiModelVo vo) {
        return StringUtils.isBlank(vo.getModelKey())
            ? vo.getModelName()
            : vo.getModelName() + "（" + vo.getModelKey() + "）";
    }

    private AiResourceGrantItemVo toItem(Long resourceId, String resourceName,
                                         Map<Long, List<Long>> roleMap, Map<Long, List<Long>> userMap) {
        AiResourceGrantItemVo item = new AiResourceGrantItemVo();
        item.setResourceId(resourceId);
        item.setResourceName(resourceName);
        item.setRoleIds(roleMap.getOrDefault(resourceId, List.of()));
        item.setUserIds(userMap.getOrDefault(resourceId, List.of()));
        return item;
    }

}
