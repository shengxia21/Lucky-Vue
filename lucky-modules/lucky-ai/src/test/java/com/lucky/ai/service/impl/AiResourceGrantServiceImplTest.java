package com.lucky.ai.service.impl;

import java.util.Collection;
import com.lucky.ai.domain.AiModel;
import com.lucky.ai.cache.AiCacheInvalidator;
import com.lucky.ai.domain.AiResourceGrant;
import com.lucky.ai.domain.bo.AiResourceGrantSaveBo;
import com.lucky.ai.domain.vo.AiResourceGrantExcludedVo;
import com.lucky.ai.enums.GrantSubjectType;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiAgentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.mapper.AiResourceGrantMapper;
import com.lucky.ai.grant.ResourceGrantChecker;
import com.lucky.common.core.constant.SystemConstants;
import com.lucky.common.core.exception.ServiceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 资源授权的保存边界
 * <p>
 * 超管账号和它的角色在判定侧直接放行，授权对它们不产生任何效果。
 * 这里锁两件事：这两类对象提交时直接拒绝；其余对象按「先清空再写入」覆盖保存。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiResourceGrantServiceImplTest {

    private static final Long RESOURCE_ID = 2200000000000000001L;

    @Mock
    private AiResourceGrantMapper grantMapper;
    @Mock
    private AiAgentMapper agentMapper;
    @Mock
    private AiKnowledgeBaseMapper knowledgeBaseMapper;
    @Mock
    private AiModelMapper modelMapper;
    @Mock
    private ResourceGrantChecker resourceGrantChecker;
    @Mock
    private AiCacheInvalidator cacheInvalidator;

    @InjectMocks
    private AiResourceGrantServiceImpl grantService;

    @Test
    @DisplayName("保存授权：超级管理员的角色与账号都不允许被授权，且不触碰已有授权")
    void saveRejectedForSuperAdmin() {
        assertThatThrownBy(() -> grantService.saveGrants(saveBo(List.of(SystemConstants.SUPER_ADMIN_ROLE_ID), List.of())))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("超级管理员");
        assertThatThrownBy(() -> grantService.saveGrants(saveBo(List.of(), List.of(SystemConstants.SUPER_ADMIN_USER_ID))))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("超级管理员");

        verifyNoInteractions(grantMapper, resourceGrantChecker, cacheInvalidator);
    }

    @Test
    @DisplayName("保存授权：先清空该资源的角色与用户授权，再批量写入本次提交的对象，重复ID只保留一个")
    void saveOverwritesGrants() {
        when(modelMapper.selectById(RESOURCE_ID)).thenReturn(new AiModel());
        when(grantMapper.insertBatch(any())).thenReturn(true);

        assertThat(grantService.saveGrants(saveBo(List.of(3L, 3L, 4L), List.of(9L)))).isTrue();

        InOrder order = inOrder(grantMapper, resourceGrantChecker, cacheInvalidator);
        order.verify(grantMapper).deleteByResourceAndSubject(ResourceGrantType.MODEL, RESOURCE_ID, GrantSubjectType.ROLE);
        order.verify(grantMapper).deleteByResourceAndSubject(ResourceGrantType.MODEL, RESOURCE_ID, GrantSubjectType.USER);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<AiResourceGrant>> captor = ArgumentCaptor.forClass(Collection.class);
        order.verify(grantMapper).insertBatch(captor.capture());
        // 模型授权变了必须让智能体装配缓存失效，否则要到重启或改智能体配置才生效
        order.verify(resourceGrantChecker).evictCache();
        order.verify(cacheInvalidator).invalidateAgentRuntime();

        assertThat(captor.getValue())
            .extracting(AiResourceGrant::getSubjectType, AiResourceGrant::getSubjectId)
            .containsExactly(
                tuple(GrantSubjectType.ROLE.getCode(), 3L),
                tuple(GrantSubjectType.ROLE.getCode(), 4L),
                tuple(GrantSubjectType.USER.getCode(), 9L));
    }

    @Test
    @DisplayName("保存授权：对象全部为空时只清空，不产生写入")
    void saveEmptyOnlyClears() {
        when(modelMapper.selectById(RESOURCE_ID)).thenReturn(new AiModel());

        assertThat(grantService.saveGrants(saveBo(List.of(), List.of()))).isTrue();

        verify(grantMapper, never()).insertBatch(any());
        verify(grantMapper).deleteByResourceAndSubject(ResourceGrantType.MODEL, RESOURCE_ID, GrantSubjectType.ROLE);
        verify(grantMapper).deleteByResourceAndSubject(ResourceGrantType.MODEL, RESOURCE_ID, GrantSubjectType.USER);
    }

    @Test
    @DisplayName("保存授权：被授权资源不存在时拒绝，不清理已有授权也不写入")
    void saveRejectedForMissingResource() {
        when(modelMapper.selectById(RESOURCE_ID)).thenReturn(null);

        assertThatThrownBy(() -> grantService.saveGrants(saveBo(List.of(3L), List.of())))
            .isInstanceOf(ServiceException.class)
            .hasMessageContaining("被授权资源不存在");

        verifyNoInteractions(grantMapper, resourceGrantChecker, cacheInvalidator);
    }

    @Test
    @DisplayName("不允许被授权的对象：返回超管账号与其角色，供授权页从下拉里剔除")
    void excludedSubjects() {
        AiResourceGrantExcludedVo vo = grantService.queryExcludedSubjects();

        assertThat(vo.getRoleIds()).containsExactly(SystemConstants.SUPER_ADMIN_ROLE_ID);
        assertThat(vo.getUserIds()).containsExactly(SystemConstants.SUPER_ADMIN_USER_ID);
    }

    private AiResourceGrantSaveBo saveBo(List<Long> roleIds, List<Long> userIds) {
        AiResourceGrantSaveBo bo = new AiResourceGrantSaveBo();
        bo.setResourceType(ResourceGrantType.MODEL.getCode());
        bo.setResourceId(RESOURCE_ID);
        bo.setRoleIds(roleIds);
        bo.setUserIds(userIds);
        return bo;
    }

}
