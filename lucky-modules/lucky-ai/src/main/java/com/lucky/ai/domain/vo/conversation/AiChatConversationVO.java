package com.lucky.ai.domain.vo.conversation;

import com.lucky.ai.domain.AiChatConversation;
import com.lucky.ai.domain.AiChatRole;
import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import org.dromara.core.trans.anno.Trans;
import org.dromara.core.trans.constant.TransType;
import org.dromara.core.trans.vo.VO;

import java.time.LocalDateTime;

/**
 * AI 聊天对话响应VO
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiChatConversation.class)
public class AiChatConversationVO implements VO {

    /**
     * 对话编号
     */
    private Long id;

    /**
     * 用户编号
     */
    private Long userId;

    /**
     * 对话标题
     */
    private String title;

    /**
     * 是否置顶（Y是 N否）
     */
    private String pinned;

    /**
     * 角色编号
     */
    @Trans(type = TransType.SIMPLE, target = AiChatRole.class, fields = {"avatar", "persona"}, refs = {"avatar", "persona"})
    private Long roleId;

    /**
     * 角色头像
     */
    private String avatar;

    /**
     * 角色设定
     */
    private String persona;

    /**
     * 携带历史消息数
     */
    private Integer historyMessageCount;

    /**
     * 消息总数
     */
    private Integer messageTotal;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

}