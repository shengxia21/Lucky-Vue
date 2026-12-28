package com.lucky.ai.grant;

import com.lucky.ai.context.AiUserContext;

import com.lucky.ai.domain.AiResourceGrant;
import com.lucky.ai.enums.GrantSubjectType;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiResourceGrantMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 资源授权判定测试
 * <p>
 * 覆盖「按资源启用」的核心语义：未配置不限制、配置后按角色/用户命中、
 * 超管与无登录态直通、列表批量过滤。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class ResourceGrantCheckerTest {

    @Mock
    private AiResourceGrantMapper grantMapper;

    @InjectMocks
    private ResourceGrantChecker checker;

    @AfterEach
    void clearContext() {
        AiUserContext.clear();
    }

    @Test
    @DisplayName("资源未配置授权时应放行")
    void shouldAllowWhenNoGrantConfigured() {
        AiUserContext.set(user(100L));
        when(grantMapper.selectEnabledByResourceIds(eq(ResourceGrantType.AGENT), anyCollection()))
            .thenReturn(List.of());

        assertThat(checker.canAccess(ResourceGrantType.AGENT, 1L)).isTrue();
    }

    @Test
    @DisplayName("命中授权角色时应放行")
    void shouldAllowWhenRoleMatched() {
        AiUserContext.set(user(100L, 9L));
        when(grantMapper.selectEnabledByResourceIds(eq(ResourceGrantType.AGENT), anyCollection()))
            .thenReturn(List.of(grant(ResourceGrantType.AGENT, 1L, GrantSubjectType.ROLE, 9L)));

        assertThat(checker.canAccess(ResourceGrantType.AGENT, 1L)).isTrue();
    }

    @Test
    @DisplayName("配置了授权但角色不匹配时应拒绝")
    void shouldDenyWhenRoleNotMatched() {
        AiUserContext.set(user(100L, 8L));
        when(grantMapper.selectEnabledByResourceIds(eq(ResourceGrantType.AGENT), anyCollection()))
            .thenReturn(List.of(grant(ResourceGrantType.AGENT, 1L, GrantSubjectType.ROLE, 9L)));

        assertThat(checker.canAccess(ResourceGrantType.AGENT, 1L)).isFalse();
    }

    @Test
    @DisplayName("按用户授权时应按用户ID命中")
    void shouldAllowWhenUserMatched() {
        AiUserContext.set(user(100L));
        when(grantMapper.selectEnabledByResourceIds(eq(ResourceGrantType.KB), anyCollection()))
            .thenReturn(List.of(grant(ResourceGrantType.KB, 2L, GrantSubjectType.USER, 100L)));

        assertThat(checker.canAccess(ResourceGrantType.KB, 2L)).isTrue();
    }

    @Test
    @DisplayName("超级管理员不受资源授权限制")
    void shouldAllowSuperAdmin() {
        AiUserContext.set(new AiUserContext(1L, 1L, true, Set.of("*"), Set.of()));

        assertThat(checker.canAccess(ResourceGrantType.MODEL, 1L)).isTrue();
        verifyNoInteractions(grantMapper);
    }

    @Test
    @DisplayName("无登录态的内部调用不受资源授权限制")
    void shouldAllowAnonymous() {
        AiUserContext.set(AiUserContext.anonymous());

        assertThat(checker.canAccess(ResourceGrantType.MODEL, 1L)).isTrue();
        verifyNoInteractions(grantMapper);
    }

    @Test
    @DisplayName("批量过滤应只保留未配置授权或命中授权的资源")
    void shouldFilterAccessibleResources() {
        AiUserContext.set(user(100L, 9L));
        when(grantMapper.selectEnabledByResourceIds(eq(ResourceGrantType.AGENT), anyCollection()))
            .thenReturn(List.of(
                grant(ResourceGrantType.AGENT, 1L, GrantSubjectType.ROLE, 9L),
                grant(ResourceGrantType.AGENT, 2L, GrantSubjectType.ROLE, 8L)
            ));

        Set<Long> accessible = checker.filterAccessible(ResourceGrantType.AGENT, List.of(1L, 2L, 3L));

        // 1 命中角色，2 未命中，3 未配置授权
        assertThat(accessible).containsExactlyInAnyOrder(1L, 3L);
    }

    @Test
    @DisplayName("空资源集合应直接返回空，不查库")
    void shouldReturnEmptyWhenNoResourceIds() {
        AiUserContext.set(user(100L));

        assertThat(checker.filterAccessible(ResourceGrantType.AGENT, List.of())).isEmpty();
        verifyNoInteractions(grantMapper);
    }

    private AiUserContext user(Long userId, Long... roleIds) {
        return new AiUserContext(userId, 1L, false, Set.of(), Set.of(roleIds));
    }

    private AiResourceGrant grant(ResourceGrantType type, Long resourceId, GrantSubjectType subjectType, Long subjectId) {
        AiResourceGrant grant = new AiResourceGrant();
        grant.setResourceType(type.getCode());
        grant.setResourceId(resourceId);
        grant.setSubjectType(subjectType.getCode());
        grant.setSubjectId(subjectId);
        grant.setStatus("0");
        return grant;
    }

}
