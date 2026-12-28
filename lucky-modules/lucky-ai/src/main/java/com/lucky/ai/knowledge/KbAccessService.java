package com.lucky.ai.knowledge;

import com.lucky.ai.grant.ResourceGrantChecker;

import com.lucky.ai.context.KbVisibilityScope;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 知识库可访问性判定
 * <p>
 * 知识库有两道闸门，口径必须只有一个出口：
 * <ol>
 *     <li>资源自身声明的可见范围 {@code scope_type}（全员 / 指定部门 / 仅创建人），由 Mapper 的 SQL 下沉；</li>
 *     <li>资源授权 {@code ai_resource_grant}（角色 / 用户），本类负责。</li>
 * </ol>
 * 最终可访问 = 两者的交集。检索、问答、下拉、单点全部走这里，
 * 避免出现「检索过滤了、列表没过滤」这类看起来配了授权却处处不生效的问题。
 * <p>
 * 注意：管理列表为了让管理员能配置授权，仍按菜单权限看全量，不经过本类。
 *
 * @author lucky
 */
@ConditionalOnAiEnabled
@Component
@RequiredArgsConstructor
public class KbAccessService {

    private final AiKnowledgeBaseMapper knowledgeBaseMapper;
    private final ResourceGrantChecker resourceGrantChecker;

    /**
     * 查询当前用户可访问的知识库
     *
     * @param kbId 指定知识库，为空时返回全部可访问知识库
     * @return 可访问的知识库实体
     */
    public List<AiKnowledgeBase> visibleKnowledgeBases(Long kbId) {
        List<AiKnowledgeBase> visible = knowledgeBaseMapper.selectVisibleKbList(kbId, KbVisibilityScope.current());
        return filterGranted(visible);
    }

    /**
     * 批量查询当前用户可访问的知识库
     * <p>
     * 用于智能体绑定多个知识库等场景，口径与单库查询一致：
     * 只返回启用状态的知识库，且可见范围与资源授权缺一不可。
     *
     * @param kbIds 指定知识库ID集合，为空时返回空列表
     * @return 可访问的知识库实体
     */
    public List<AiKnowledgeBase> visibleKnowledgeBases(Collection<Long> kbIds) {
        if (kbIds == null || kbIds.isEmpty()) {
            return List.of();
        }
        List<AiKnowledgeBase> visible = knowledgeBaseMapper.selectEnabledVisibleKbByIds(kbIds, KbVisibilityScope.current());
        return filterGranted(visible);
    }

    /**
     * 在可见范围的基础上按资源授权收窄
     *
     * @param list 已通过可见范围过滤的知识库
     * @return 同时命中资源授权的知识库
     */
    public List<AiKnowledgeBase> filterGranted(List<AiKnowledgeBase> list) {
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        Set<Long> granted = resourceGrantChecker.filterAccessible(ResourceGrantType.KB, idsOf(list));
        if (granted.size() == list.size()) {
            return list;
        }
        return list.stream().filter(kb -> granted.contains(kb.getKbId())).toList();
    }

    /**
     * 判断当前用户是否可以使用某知识库
     *
     * @param kbId 知识库ID
     */
    public boolean canAccess(Long kbId) {
        return resourceGrantChecker.canAccess(ResourceGrantType.KB, kbId);
    }

    /**
     * 按资源授权过滤知识库ID
     *
     * @param kbIds 知识库ID集合
     * @return 可访问的知识库ID
     */
    public Set<Long> accessibleIds(Collection<Long> kbIds) {
        return resourceGrantChecker.filterAccessible(ResourceGrantType.KB, kbIds);
    }

    /**
     * 统计知识库已配置的授权数量，用于列表标注「已限定 N 个角色/用户」
     *
     * @param kbIds 知识库ID集合
     * @return 知识库ID与授权数量映射
     */
    public Map<Long, Integer> grantCounts(Collection<Long> kbIds) {
        return resourceGrantChecker.countByResource(ResourceGrantType.KB, kbIds);
    }

    /**
     * 判断当前用户是否可以使用某知识库，不可用时抛出可读异常
     *
     * @param kbId   知识库ID
     * @param kbName 知识库名称
     */
    public void assertAccess(Long kbId, String kbName) {
        resourceGrantChecker.assertAccess(ResourceGrantType.KB, kbId, kbName);
    }

    private List<Long> idsOf(Collection<AiKnowledgeBase> list) {
        return list.stream().map(AiKnowledgeBase::getKbId).toList();
    }

}
