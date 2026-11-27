package com.lucky.ai.support;

import com.lucky.ai.domain.AiResourceGrant;
import com.lucky.ai.enums.GrantSubjectType;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiResourceGrantMapper;
import com.lucky.common.core.exception.ServiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 资源授权判定
 * <p>
 * 采用「按资源启用」策略：某个资源没有任何授权记录时不限制，一旦配置了授权就只对授权对象开放。
 * 这样存量资源不需要一次性配全，也不会因为上线授权功能把所有人挡在门外。
 * <p>
 * 与 {@code sys_menu.perms} 的分工：菜单权限决定能不能进功能入口，
 * 本判定决定能不能使用某个具体的模型 / 智能体 / 知识库，两者并行。
 *
 * @author lucky
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ResourceGrantChecker {

    private final AiResourceGrantMapper grantMapper;

    /**
     * 判断当前用户是否可以使用某资源
     *
     * @param type       资源类型
     * @param resourceId 资源ID
     */
    public boolean canAccess(ResourceGrantType type, Long resourceId) {
        if (resourceId == null) {
            return true;
        }
        AiUserContext context = AiUserContext.capture();
        if (context.superAdmin()) {
            return true;
        }
        // 无登录态的调用来自系统内部任务（定时任务、后台批处理），不属于终端用户，不受资源授权约束
        if (context.userId() == null) {
            log.debug("无登录态调用，跳过资源授权判定 type={} resourceId={}", type.getCode(), resourceId);
            return true;
        }

        List<AiResourceGrant> grants = grantMapper.selectEnabledByResource(type, resourceId);
        if (grants.isEmpty()) {
            // 未配置授权视为不限制，保证存量资源平滑可用
            return true;
        }
        for (AiResourceGrant grant : grants) {
            if (GrantSubjectType.ROLE.is(grant.getSubjectType())
                && context.roleIds().contains(grant.getSubjectId())) {
                return true;
            }
            if (GrantSubjectType.USER.is(grant.getSubjectType())
                && Objects.equals(context.userId(), grant.getSubjectId())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 校验并抛出可读异常
     */
    public void assertAccess(ResourceGrantType type, Long resourceId, String resourceName) {
        if (!canAccess(type, resourceId)) {
            throw new ServiceException("你没有使用" + type.getLabel() + "「" + resourceName + "」的权限，请联系管理员授权");
        }
    }

    /**
     * 批量过滤可访问的资源ID
     * <p>
     * 列表场景（如知识库列表、Agent 列表）必须一次查完再筛，
     * 逐个判定会退化成 N 次数据库查询。
     *
     * @param type        资源类型
     * @param resourceIds 待判定资源ID
     * @return 可访问的资源ID
     */
    public Set<Long> filterAccessible(ResourceGrantType type, Collection<Long> resourceIds) {
        if (resourceIds == null || resourceIds.isEmpty()) {
            return Set.of();
        }
        AiUserContext context = AiUserContext.capture();
        if (context.superAdmin() || context.userId() == null) {
            return new HashSet<>(resourceIds);
        }

        Map<Long, List<AiResourceGrant>> grantMap = grantMapper
            .selectEnabledByResourceIds(type, resourceIds)
            .stream()
            .collect(Collectors.groupingBy(AiResourceGrant::getResourceId));

        Set<Long> accessible = new HashSet<>();
        for (Long resourceId : resourceIds) {
            List<AiResourceGrant> grants = grantMap.get(resourceId);
            // 未配置授权视为不限制
            if (grants == null || grants.isEmpty() || grants.stream().anyMatch(grant -> matches(grant, context))) {
                accessible.add(resourceId);
            }
        }
        return accessible;
    }

    /**
     * 授权记录是否命中当前用户
     */
    private boolean matches(AiResourceGrant grant, AiUserContext context) {
        if (GrantSubjectType.ROLE.is(grant.getSubjectType())) {
            return context.roleIds().contains(grant.getSubjectId());
        }
        if (GrantSubjectType.USER.is(grant.getSubjectType())) {
            return Objects.equals(context.userId(), grant.getSubjectId());
        }
        return false;
    }

}
