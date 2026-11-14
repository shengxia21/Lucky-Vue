package com.lucky.ai.domain.dto;

import com.lucky.ai.constant.AiScenes;
import jakarta.validation.constraints.NotEmpty;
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
    private List<AiChatMessage> messages;

}
