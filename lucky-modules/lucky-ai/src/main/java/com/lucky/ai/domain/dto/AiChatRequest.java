package com.lucky.ai.domain.dto;

import com.lucky.ai.api.AiScenes;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 对话请求
 *
 * @author lucky
 */
@Data
public class AiChatRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 消息条数上限：超长历史既放大 Token 消耗，也会拖长请求耗时
     */
    public static final int MAX_MESSAGES = 50;

    /**
     * 业务场景，用于选择模型路由
     */
    private String scene = AiScenes.CHAT;

    /**
     * 指定模型ID，为空时按场景路由
     */
    private Long modelId;

    /**
     * 消息列表
     */
    @NotEmpty(message = "消息不能为空")
    @Size(max = MAX_MESSAGES, message = "消息条数不能超过{max}条")
    @Valid
    private List<AiChatMessage> messages;

}
