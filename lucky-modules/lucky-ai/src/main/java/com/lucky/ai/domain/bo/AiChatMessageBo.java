package com.lucky.ai.domain.bo;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 对话消息
 *
 * @author lucky
 */
@Data
public class AiChatMessageBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 单条消息字符数上限
     */
    public static final int MAX_CONTENT_LENGTH = 8000;

    /**
     * 角色：system / user / assistant
     */
    private String role;

    /**
     * 内容
     */
    @Size(max = MAX_CONTENT_LENGTH, message = "单条消息不能超过{max}个字符")
    private String content;

}
