package com.lucky.ai.context;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 用户上下文
 * <p>
 * 权限指纹是智能体装配缓存的权限隔离键，必须用完整摘要而不是 32 位短哈希，
 * 否则碰撞会让不同用户共用工具集与模型链。
 *
 * @author lucky
 */
class AiUserContextTest {

    @AfterEach
    void tearDown() {
        AiUserContext.clear();
    }

    @Test
    @DisplayName("权限指纹：SHA-256 十六进制，权限与角色集合相同则一致，角色不同则不同")
    void permissionSignatureUsesSha256OfSortedSets() {
        AiUserContext first = new AiUserContext(1L, 2L, false,
            Set.of("ai:agent:list", "ai:kb:list"), Set.of(3L, 5L));
        AiUserContext sameSets = new AiUserContext(9L, 8L, false,
            Set.of("ai:kb:list", "ai:agent:list"), Set.of(5L, 3L));
        AiUserContext differentRole = new AiUserContext(1L, 2L, false,
            Set.of("ai:agent:list", "ai:kb:list"), Set.of(3L, 6L));

        assertThat(first.permissionSignature()).hasSize(64).isEqualTo(sameSets.permissionSignature());
        assertThat(first.permissionSignature()).isNotEqualTo(differentRole.permissionSignature());
    }

    @Test
    @DisplayName("权限指纹：超管固定为 root")
    void superAdminSignatureIsFixed() {
        AiUserContext admin = new AiUserContext(1L, 2L, true, Set.of(), Set.of());

        assertThat(admin.permissionSignature()).isEqualTo("root");
    }

}
