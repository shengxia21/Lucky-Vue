package com.lucky.ai.grant;

import com.lucky.ai.context.AiUserContext;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.lucky.ai.domain.AiResourceGrant;
import com.lucky.ai.enums.GrantSubjectType;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiResourceGrantMapper;
import com.lucky.common.core.exception.ServiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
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
 * 与 {@code sys_menu.perms} 的分工：菜单权限决定能不能进功能入口（管理面），
 * 本判定决定能不能使用某个具体的模型 / 智能体 / 知识库（使用面），两者并行。
 * 管理列表为了让管理员能配置授权，不按授权过滤；消费侧的下拉、单点、检索统一走本判定。
 * <p>
 * 判定结果按 HTTP 请求缓存：同一次请求里多次判定同一资源只查一次库。
 * 缓存挂在 request scope 上，请求结束自动释放，不会因为线程池复用而串号。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Component
@RequiredArgsConstructor
public class ResourceGrantChecker {

    private static final String CACHE_ATTRIBUTE = ResourceGrantChecker.class.getName() + ".GRANT_CACHE";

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

        List<AiResourceGrant> grants = listByResource(type, resourceId);
        if (grants.isEmpty()) {
            // 未配置授权视为不限制，保证存量资源平滑可用
            return true;
        }
        return grants.stream().anyMatch(grant -> matches(grant, context));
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
     * 列表场景（如知识库下拉、Agent 下拉）必须一次查完再筛，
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

        Map<Long, List<AiResourceGrant>> grantMap = loadGrants(type, resourceIds);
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
     * 统计资源已配置的授权数量
     * <p>
     * 列表页用它展示「已限定 N 个角色/用户」，让管理员一眼看到资源是否已收口，
     * 不用再跳去授权页逐个确认。
     *
     * @param type        资源类型
     * @param resourceIds 资源ID集合
     * @return 资源ID与授权数量映射，未配置的资源也会出现在结果中
     */
    public Map<Long, Integer> countByResource(ResourceGrantType type, Collection<Long> resourceIds) {
        if (resourceIds == null || resourceIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<AiResourceGrant>> grantMap = loadGrants(type, resourceIds);
        Map<Long, Integer> counts = new HashMap<>(resourceIds.size());
        for (Long resourceId : resourceIds) {
            counts.put(resourceId, grantMap.getOrDefault(resourceId, List.of()).size());
        }
        return counts;
    }

    /**
     * 查询某资源的全部启用授权
     */
    public List<AiResourceGrant> listByResource(ResourceGrantType type, Long resourceId) {
        List<AiResourceGrant> grants = loadGrants(type, List.of(resourceId)).get(resourceId);
        return grants == null ? List.of() : grants;
    }

    /**
     * 清除当前请求的判定缓存
     * <p>
     * 授权变更后调用：同一个请求内改完再读，不能读到改之前的快照。
     */
    public void evictCache() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            attributes.removeAttribute(CACHE_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        }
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

    /**
     * 批量读取授权记录，命中请求缓存的资源不再查库
     */
    private Map<Long, List<AiResourceGrant>> loadGrants(ResourceGrantType type, Collection<Long> resourceIds) {
        Set<Long> ids = resourceIds.stream()
            .filter(Objects::nonNull)
            .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<Long, List<AiResourceGrant>> result = new HashMap<>(ids.size());
        if (ids.isEmpty()) {
            return result;
        }

        RequestGrantCache cache = requestCache();
        List<Long> missing = new ArrayList<>();
        for (Long id : ids) {
            List<AiResourceGrant> cached = cache == null ? null : cache.get(type, id);
            if (cached != null) {
                result.put(id, cached);
            } else {
                missing.add(id);
            }
        }
        if (missing.isEmpty()) {
            return result;
        }

        Map<Long, List<AiResourceGrant>> loaded = grantMapper.selectEnabledByResourceIds(type, missing)
            .stream()
            .collect(Collectors.groupingBy(AiResourceGrant::getResourceId));

        for (Long id : missing) {
            List<AiResourceGrant> grants = loaded.getOrDefault(id, List.of());
            result.put(id, grants);
            if (cache != null) {
                cache.put(type, id, grants);
            }
        }
        return result;
    }

    /**
     * 取当前请求的判定缓存，非 Web 线程（异步任务）返回 null，退化为每次查库；
     * 异步链路请优先使用批量判定方法一次性查询，避免逐条回源
     */
    private RequestGrantCache requestCache() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return null;
        }
        Object cached = attributes.getAttribute(CACHE_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        if (cached instanceof RequestGrantCache cache) {
            return cache;
        }
        RequestGrantCache created = new RequestGrantCache();
        attributes.setAttribute(CACHE_ATTRIBUTE, created, RequestAttributes.SCOPE_REQUEST);
        return created;
    }

    /**
     * 请求级授权判定缓存，挂在 request scope 上，请求结束自动释放
     */
    private static final class RequestGrantCache {

        private final Map<String, List<AiResourceGrant>> grants = new HashMap<>();

        private List<AiResourceGrant> get(ResourceGrantType type, Long resourceId) {
            return grants.get(type.getCode() + ":" + resourceId);
        }

        private void put(ResourceGrantType type, Long resourceId, List<AiResourceGrant> value) {
            grants.put(type.getCode() + ":" + resourceId, value);
        }

    }

}
