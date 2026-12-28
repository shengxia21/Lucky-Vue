package com.lucky.ai.support;

import java.util.Objects;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.grant.ResourceGrantChecker;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.system.api.UserService;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 列表行回填与唯一性校验的公共支撑
 * <p>
 * 管理列表既要带出名称（厂商、用户昵称），又要标注当前账号能否使用（资源授权结论），
 * 使用面的下拉列表还要按授权收窄；这些逻辑在模型、智能体、知识库、审批与调用日志服务里反复出现，
 * 收口到这里保证各处口径一致。
 *
 * @author lucky
 */
public final class RowFillers {

    private RowFillers() {
    }

    /**
     * 使用面列表按资源授权收窄：未授权的资源不出现在下拉中
     *
     * @param checker 资源授权判定
     * @param type    资源类型
     * @param list    待收窄的列表
     * @param idGetter 资源ID提取
     * @return 收窄后的列表
     */
    public static <T> List<T> filterAccessible(ResourceGrantChecker checker, ResourceGrantType type, List<T> list,
                                               Function<T, Long> idGetter) {
        return keepAccessible(list, idGetter, ids -> checker.filterAccessible(type, ids));
    }

    /**
     * 按给定的可访问ID集合收窄列表，全部可访问时原样返回
     *
     * @param list            待收窄的列表
     * @param idGetter        资源ID提取
     * @param accessibleLoader 可访问ID查询
     * @return 收窄后的列表
     */
    public static <T> List<T> keepAccessible(List<T> list, Function<T, Long> idGetter,
                                             Function<List<Long>, Set<Long>> accessibleLoader) {
        if (list == null || list.isEmpty()) {
            return list == null ? List.of() : list;
        }
        Set<Long> accessible = accessibleLoader.apply(list.stream().map(idGetter).toList());
        if (accessible.size() == list.size()) {
            return list;
        }
        return list.stream().filter(item -> accessible.contains(idGetter.apply(item))).toList();
    }

    /**
     * 提取列表中的非空去重ID，用于按当前页批量查询关联名称
     *
     * @param list     列表，可为空
     * @param idGetter ID提取
     * @return 去重后的非空ID列表
     */
    public static <T> List<Long> distinctIds(List<T> list, Function<T, Long> idGetter) {
        if (list == null || list.isEmpty()) {
            return List.of();
        }
        return list.stream().map(idGetter).filter(Objects::nonNull).distinct().toList();
    }

    /**
     * 管理列表回填当前账号的使用授权结论
     * <p>
     * 管理列表按菜单权限看全量，资源授权只约束使用面，两者并行；
     * 授权结论随行返回，页面才能区分「能配置但没被授权使用」。
     *
     * @param checker       资源授权判定
     * @param type          资源类型
     * @param list          管理列表
     * @param idGetter      资源ID提取
     * @param grantedSetter 授权结论写入
     */
    public static <T> void fillGranted(ResourceGrantChecker checker, ResourceGrantType type, List<T> list,
                                       Function<T, Long> idGetter, BiConsumer<T, Boolean> grantedSetter) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Set<Long> granted = checker.filterAccessible(type, list.stream().map(idGetter).toList());
        list.forEach(item -> grantedSetter.accept(item, granted.contains(idGetter.apply(item))));
    }

    /**
     * 按用户ID批量回填昵称；系统记录与已删除用户留空，由页面兜底
     *
     * @param userService  系统用户接口
     * @param list         列表
     * @param userIdGetter 用户ID提取
     * @param nickSetter   昵称写入
     */
    public static <T> void fillUserNicknames(UserService userService, List<T> list,
                                             Function<T, Long> userIdGetter, BiConsumer<T, String> nickSetter) {
        fillNames(list, userIdGetter, nickSetter, () -> {
            Set<Long> userIds = list.stream().map(userIdGetter)
                .filter(userId -> userId != null && userId > 0)
                .collect(Collectors.toSet());
            return userIds.isEmpty() ? Map.of() : userService.selectUserNicksByIds(userIds);
        });
    }

    /**
     * 按名称映射批量回填展示名称；取不到名称时留空，由页面回退显示ID
     *
     * @param list       列表
     * @param idGetter   ID提取
     * @param nameSetter 名称写入
     * @param nameLoader 名称映射加载
     */
    public static <T> void fillNames(List<T> list, Function<T, Long> idGetter, BiConsumer<T, String> nameSetter,
                                     Supplier<Map<Long, String>> nameLoader) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Map<Long, String> names = nameLoader.get();
        list.forEach(item -> {
            Long id = idGetter.apply(item);
            if (id != null) {
                nameSetter.accept(item, names.get(id));
            }
        });
    }

    /**
     * 唯一性校验：占用数量大于 0 时抛出可读业务异常，避免把数据库唯一键异常抛给前端
     *
     * @param occupied 占用数量
     * @param itemName 被占用项名称（如「智能体编码」）
     * @param value    被占用的取值
     */
    public static void assertUnique(long occupied, String itemName, String value) {
        if (occupied > 0) {
            throw new ServiceException(itemName + "已存在：" + value);
        }
    }

}
