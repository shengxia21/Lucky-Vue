package com.lucky.ai.service;

import com.lucky.ai.domain.query.message.AiChatMessageQuery;
import com.lucky.ai.domain.vo.message.AiChatMessageVO;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.mybatis.core.page.TableDataInfo;

import java.util.List;

/**
 * AI 聊天消息Service接口
 *
 * @author lucky
 */
public interface IAiChatMessageService {

    /**
     * 查询【我的】指定对话的消息列表
     *
     * @param conversationId 会话ID
     * @return 聊天消息列表
     */
    List<AiChatMessageVO> selectMyChatMessageListByConversationId(Long conversationId);

    /**
     * 删除【我的】消息
     *
     * @param ids 消息编号数组
     * @return 结果
     */
    int deleteMyChatMessageByIds(Long[] ids);

    /**
     * 查询聊天消息分页列表
     *
     * @param pageQuery 分页查询参数
     * @param query     查询参数
     * @return 聊天消息分页列表
     */
    TableDataInfo<AiChatMessageVO> selectChatMessageList(PageQuery pageQuery, AiChatMessageQuery query);

}