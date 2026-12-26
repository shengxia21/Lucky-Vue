package com.lucky.ai.controller;

import com.lucky.ai.domain.bo.AiMcpServerBo;
import com.lucky.ai.domain.bo.AiToolBo;
import com.lucky.common.log.annotation.Log;
import com.lucky.common.log.enums.BusinessType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 工具与 MCP 配置变更审计
 * <p>
 * 工具与 MCP 配置直接决定可执行的外部动作（命令、地址、本地方法），新增、修改、删除都必须
 * 打上操作日志注解，写入操作审计后才能追溯是谁改了配置。
 *
 * @author lucky
 */
class AiConfigAuditTest {

    @Test
    @DisplayName("工具配置的新增、修改、删除都带操作日志注解")
    void toolConfigChangesAreAudited() throws Exception {
        assertAudited(AiToolController.class, "add", BusinessType.INSERT, AiToolBo.class);
        assertAudited(AiToolController.class, "edit", BusinessType.UPDATE, AiToolBo.class);
        assertAudited(AiToolController.class, "remove", BusinessType.DELETE, Long[].class);
    }

    @Test
    @DisplayName("MCP 配置的新增、修改、删除都带操作日志注解")
    void mcpConfigChangesAreAudited() throws Exception {
        assertAudited(AiMcpServerController.class, "add", BusinessType.INSERT, AiMcpServerBo.class);
        assertAudited(AiMcpServerController.class, "edit", BusinessType.UPDATE, AiMcpServerBo.class);
        assertAudited(AiMcpServerController.class, "remove", BusinessType.DELETE, Long[].class);
    }

    private void assertAudited(Class<?> controller, String methodName, BusinessType businessType,
                               Class<?>... parameterTypes) throws Exception {
        Method method = controller.getMethod(methodName, parameterTypes);
        Log log = method.getAnnotation(Log.class);
        assertThat(log).as(controller.getSimpleName() + "#" + methodName + " 缺少 @Log").isNotNull();
        assertThat(log.businessType()).isEqualTo(businessType);
        assertThat(log.title()).isNotBlank();
    }

}
