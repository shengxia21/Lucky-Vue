package com.lucky.ai.domain.query.conversation;

import com.lucky.common.core.enumeration.InEnum;
import com.lucky.common.core.enums.YesNo;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 批量置顶我的聊天对话请求对象
 *
 * @author lucky
 */
@Data
public class AiChatConversationPinnedMyQuery {

    /**
     * 对话编号列表
     */
    @NotEmpty(message = "对话编号列表不能为空")
    private List<Long> ids;

    /**
     * 是否置顶（Y是 N否）
     */
    @NotNull(message = "是否置顶不能为空")
    @InEnum(YesNo.class)
    private String pinned;

}
