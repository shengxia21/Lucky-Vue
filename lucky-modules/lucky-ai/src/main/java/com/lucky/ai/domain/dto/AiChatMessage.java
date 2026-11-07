package com.lucky.ai.domain.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 对话消息
 *
 * @author lucky
 */
@Data
public class AiChatMessage implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 角色：system / user / assistant
     */
    private String role;

    /**
     * 内容
     */
    private String content;

}
