package com.lucky.ai.context;

import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.RequestAttributes;
import cn.dev33.satoken.stp.StpUtil;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.satoken.utils.LoginHelper;
import com.lucky.system.api.domain.RoleDTO;
import com.lucky.system.api.model.LoginUser;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AI 请求用户上下文
 * <p>
 * Sa-Token 的登录态存放在 ThreadLocal 中，只在处理请求的线程可见。
 * 智能体对话会把装配与执行整体提交到线程池，此时直接调用 {@code LoginHelper}
 * 会抛 {@code SaTokenContextException}，因此必须在请求线程内先抓取一份快照，
 * 随任务一起带进异步线程。
 * <p>
 * 这里只保存业务真正需要的字段：用户、部门、是否超管、权限集合。
 * 不复制 Sa-Token 的请求/响应对象，避免异步线程访问已回收的 Servlet 资源。
 *
 * @param userId      用户ID，未登录时为空
 * @param deptId      部门ID，可为空
 * @param superAdmin  是否超级管理员
 * @param permissions 权限标识集合，未登录时为空集合
 * @param roleIds     角色ID集合，资源授权按角色匹配，未登录时为空集合
 * @author lucky
 */
public record AiUserContext(Long userId, Long deptId, boolean superAdmin, Set<String> permissions,
                            Set<Long> roleIds) {

    private static final ThreadLocal<AiUserContext> HOLDER = new ThreadLocal<>();

    /**
     * 请求级快照属性名：同一次请求内多次抓取用户上下文时复用，避免重复读取 Sa-Token 权限与角色列表
     */
    private static final String REQUEST_CACHE_ATTRIBUTE = AiUserContext.class.getName() + ".REQUEST_SNAPSHOT";

    /**
     * 在请求线程内抓取当前登录用户，非 Web 线程返回匿名上下文
     * <p>
     * 若当前线程已绑定快照（异步任务由请求线程提交并已 {@link #set} 过），直接复用，
     * 不再回读 Sa-Token——异步线程里读不到登录态，回读只会拿到匿名上下文。
     *
     * @return 用户上下文快照
     */
    public static AiUserContext capture() {
        AiUserContext bound = HOLDER.get();
        if (bound != null) {
            return bound;
        }
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            Object cached = attributes.getAttribute(REQUEST_CACHE_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
            if (cached instanceof AiUserContext context) {
                return context;
            }
        }
        try {
            if (!LoginHelper.isLogin()) {
                return anonymous();
            }
            List<String> permissionList = StpUtil.getPermissionList();
            AiUserContext snapshot = new AiUserContext(
                LoginHelper.getUserId(),
                LoginHelper.getDeptId(),
                LoginHelper.isSuperAdmin(),
                permissionList == null ? Set.of() : Set.copyOf(permissionList),
                extractRoleIds()
            );
            if (attributes != null) {
                attributes.setAttribute(REQUEST_CACHE_ATTRIBUTE, snapshot, RequestAttributes.SCOPE_REQUEST);
            }
            return snapshot;
        } catch (Exception e) {
            // 非 Web 线程或未登录，按最小权限处理
            return anonymous();
        }
    }

    /**
     * 匿名上下文，不持有任何权限
     */
    public static AiUserContext anonymous() {
        return new AiUserContext(null, null, false, Set.of(), Set.of());
    }

    /**
     * 提取当前用户的角色ID
     * <p>
     * 角色授权是主要粒度，取不到时返回空集合而不抛异常：
     * 未登录或定时任务场景按「无角色」处理，由调用方决定放行与否。
     */
    private static Set<Long> extractRoleIds() {
        try {
            LoginUser loginUser = LoginHelper.getLoginUser();
            if (loginUser == null || loginUser.getRoles() == null) {
                return Set.of();
            }
            return loginUser.getRoles().stream()
                .map(RoleDTO::getRoleId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        } catch (Exception e) {
            return Set.of();
        }
    }

    /**
     * 读取当前线程绑定的上下文，未绑定时返回 null
     */
    public static AiUserContext get() {
        return HOLDER.get();
    }

    /**
     * 绑定上下文到当前线程
     */
    public static void set(AiUserContext context) {
        HOLDER.set(context);
    }

    /**
     * 清理当前线程绑定，避免线程池复用导致串号
     */
    public static void clear() {
        HOLDER.remove();
    }

    /**
     * 当前线程的权限指纹，用于智能体装配缓存的键
     * <p>
     * 工具可见性依赖用户权限，若缓存只按智能体配置做键，
     * 先装配的人会把结果共享给后续用户，因此把权限指纹并入缓存键。
     */
    public static String currentSignature() {
        AiUserContext context = HOLDER.get();
        return context == null ? "anon" : context.permissionSignature();
    }

    /**
     * 是否具备指定权限，权限为空表示不校验
     *
     * @param permission 权限标识
     */
    public boolean hasPermission(String permission) {
        if (StringUtils.isBlank(permission) || superAdmin) {
            return true;
        }
        return permissions.contains(permission) || permissions.contains("*");
    }

    /**
     * 转换为知识库可见范围
     */
    public KbVisibilityScope visibilityScope() {
        return new KbVisibilityScope(userId, deptId, superAdmin);
    }

    /**
     * 权限指纹：超管固定 root，其余按权限与角色集合排序后取 SHA-256
     * <p>
     * 角色也必须进指纹：智能体装配时会解析模型，而模型授权是按角色判定的。
     * 只算权限的话，两个权限相同、角色不同的用户会共用同一份装配结果，
     * 后一个人就能用到前一个人被授权、自己没被授权的模型。
     * <p>
     * 不能压成 32 位 hashCode：这条指纹是装配缓存的权限隔离键，碰撞意味着跨用户复用工具集与模型链。
     */
    public String permissionSignature() {
        if (superAdmin) {
            return "root";
        }
        // 权限按「长度:内容」拼接，避免权限文本含分隔符时两组不同集合拼出同一个字符串
        StringBuilder joined = new StringBuilder();
        permissions.stream().sorted()
            .forEach(permission -> joined.append(permission.length()).append(':').append(permission).append(','));
        joined.append('|');
        roleIds.stream().sorted().forEach(roleId -> joined.append(roleId).append(','));
        return sha256(joined.toString());
    }

    private static String sha256(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 是 JDK 必备算法，不会走到这里；兜底返回原文，宁可键变长也不降级为短哈希
            return text;
        }
    }

}
