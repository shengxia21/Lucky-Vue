package com.lucky.ai.domain.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 智能体对话请求
 *
 * @author lucky
 */
@Data
public class AgentChatRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 单轮输入字符数上限
     */
    public static final int MAX_MESSAGE_LENGTH = 4000;

    /**
     * 智能体ID，与 agentCode 二选一
     */
    private Long agentId;

    /**
     * 智能体编码
     */
    private String agentCode;

    /**
     * 用户输入
     */
    @NotBlank(message = "问题不能为空")
    @Size(max = MAX_MESSAGE_LENGTH, message = "输入内容不能超过{max}个字符")
    private String message;

}
