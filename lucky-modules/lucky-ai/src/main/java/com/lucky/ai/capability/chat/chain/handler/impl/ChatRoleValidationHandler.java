package com.lucky.ai.capability.chat.chain.handler.impl;

import cn.hutool.core.util.ObjUtil;
import com.lucky.ai.capability.chat.chain.context.ChatStreamContext;
import com.lucky.ai.capability.chat.chain.handler.ChatStreamHandler;
import com.lucky.ai.domain.AiChatRole;
import com.lucky.ai.service.IAiChatRoleService;
import jakarta.annotation.Resource;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 角色校验处理器
 *
 * @author lucky
 */
@Component
@Order(2)
public class ChatRoleValidationHandler implements ChatStreamHandler {

    @Resource
    private IAiChatRoleService chatRoleService;

    @Override
    public String getName() {
        return "角色校验处理器";
    }

    @Override
    public void handle(ChatStreamContext context) {
        // 配置了角色才校验并写入上下文（角色存在且未禁用，否则抛出业务异常），未配置角色时保持为 null
        if (ObjUtil.isNotNull(context.getConversation().getRoleId())) {
            AiChatRole chatRole = chatRoleService.validateChatRole(context.getConversation().getRoleId());
            context.setChatRole(chatRole);
        }
    }

}
