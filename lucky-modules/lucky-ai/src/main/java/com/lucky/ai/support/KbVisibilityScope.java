package com.lucky.ai.support;

import com.lucky.common.satoken.utils.LoginHelper;

/**
 * 知识库可见范围上下文
 * <p>
 * 知识库的可见性由资源自身声明（{@code scope_type} + {@code dept_ids}），不是角色的数据范围，
 * 因此不走 {@code @DataPermission}。本对象只承载"当前用户是谁"，具体 SQL 条件由
 * {@code AiKnowledgeBaseMapper} 统一下沉，保证列表与检索两处口径一致。
 * <p>
 * 未登录（如内部调用未携带用户）时 {@code userId} 为空，查询侧按最严格策略处理，不放行任何数据。
 *
 * @param userId     当前用户ID
 * @param deptId     当前用户部门ID，可为空
 * @param superAdmin 是否超级管理员，超管不受可见范围限制
 * @author lucky
 */
public record KbVisibilityScope(Long userId, Long deptId, boolean superAdmin) {

    /**
     * 读取当前登录用户构造可见范围
     * <p>
     * 优先取异步线程上绑定的用户上下文；没有绑定时回落到 Sa-Token。
     * 两者都拿不到（如定时任务、线程池线程）时按最小权限返回，
     * 不能抛异常——检索链路会因此整体失败。
     *
     * @return 当前用户可见范围，未登录时返回空用户上下文
     */
    public static KbVisibilityScope current() {
        AiUserContext context = AiUserContext.get();
        if (context != null) {
            return context.visibilityScope();
        }
        try {
            if (!LoginHelper.isLogin()) {
                return new KbVisibilityScope(null, null, false);
            }
            return new KbVisibilityScope(LoginHelper.getUserId(), LoginHelper.getDeptId(), LoginHelper.isSuperAdmin());
        } catch (Exception e) {
            return new KbVisibilityScope(null, null, false);
        }
    }

    /**
     * 构造指定用户的可见范围
     *
     * @param userId     用户ID
     * @param deptId     部门ID
     * @param superAdmin 是否超级管理员
     * @return 可见范围
     */
    public static KbVisibilityScope of(Long userId, Long deptId, boolean superAdmin) {
        return new KbVisibilityScope(userId, deptId, superAdmin);
    }

    /**
     * 不受限制的可见范围，供系统内部流程使用
     *
     * @return 可见范围
     */
    public static KbVisibilityScope unrestricted() {
        return new KbVisibilityScope(null, null, true);
    }

}
