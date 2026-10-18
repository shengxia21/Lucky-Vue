package com.lucky.common.ai.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 聊天消息类型
 *
 * @author lucky
 */
@Getter
@RequiredArgsConstructor
public enum MessageType {

    USER("user", "用户消息"),
    ASSISTANT("assistant", "助手消息"),
    SYSTEM("system", "系统消息"),
    TOOL("tool", "工具消息");

    private final String value;
    private final String info;

}
