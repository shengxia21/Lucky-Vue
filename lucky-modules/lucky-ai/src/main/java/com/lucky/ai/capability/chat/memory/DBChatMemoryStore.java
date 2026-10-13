package com.lucky.ai.capability.chat.memory;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.lucky.ai.domain.AiChatMessage;
import com.lucky.ai.enums.FlowStatus;
import com.lucky.ai.mapper.AiChatMessageMapper;
import com.lucky.common.ai.chat.memory.ChatMemoryStore;
import jakarta.annotation.Resource;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.Assert;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 数据库聊天消息存储库
 *
 * @author lucky
 */
@Component
public class DBChatMemoryStore implements ChatMemoryStore<AiChatMessage> {

    @Resource
    private AiChatMessageMapper chatMessageMapper;

    /**
     * 成对保存用户消息与助手占位消息
     *
     * @param userMessage      用户消息
     * @param assistantMessage 助手占位消息
     * @return 保存后的一轮对话（含编号、回复编号与创建时间），供责任链后续处理器装配与终结回填使用
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public ChatMemoryRound<AiChatMessage> save(AiChatMessage userMessage, AiChatMessage assistantMessage) {
        Assert.notNull(userMessage, "userMessage cannot be null");
        Assert.notNull(assistantMessage, "assistantMessage cannot be null");
        Assert.notNull(userMessage.getConversationId(), "conversationId cannot be null");
        chatMessageMapper.insert(userMessage);
        // 回复关系依据存储生成的用户消息编号回填
        assistantMessage.setReplyId(userMessage.getId());
        chatMessageMapper.insert(assistantMessage);
        // 编号与插入填充写回的创建时间随实体一并返回，供责任链后续处理器装配与终结回填使用
        return new ChatMemoryRound<>(userMessage, assistantMessage);
    }

    /**
     * 更新方法（用于助手占位消息的流状态推进与聚合内容回填）
     *
     * @param chatMessage 聊天消息（编号必填，仅携带需更新的字段）
     */
    @Override
    public void update(AiChatMessage chatMessage) {
        Assert.notNull(chatMessage, "chatMessage cannot be null");
        Assert.notNull(chatMessage.getId(), "chatMessage id cannot be null");
        chatMessageMapper.updateById(chatMessage);
    }

    /**
     * 查询最近 N 轮完整对话（用户消息 + 其助手回复，按用户消息创建时间正序：旧 → 新）
     *
     * @param conversationId 会话id
     * @param rounds         最大轮次数量
     * @return 完整的对话轮次列表（按时间正序，最新一轮在末尾）
     */
    @Override
    public List<ChatMemoryRound<AiChatMessage>> findRecentRounds(Long conversationId, Integer rounds) {
        Assert.notNull(conversationId, "conversationId cannot be null");
        Assert.notNull(rounds, "rounds cannot be null");
        Assert.isTrue(rounds > 0, "rounds must be greater than 0");
        // EXISTS 子查询把"助手回复存在且其用户消息可入上下文"直接作为查询条件：取回的消息必能配成完整轮次，
        // 窗口边界处关联不到用户消息的助手消息（其用户消息落在窗口外）在 SQL 层面即被排除，不会占用取数名额；
        // 依赖 ai_chat_message(reply_id) 索引（该列本质是自连接外键，缺失会导致每次取历史都退化为全表扫描）
        List<AiChatMessage> messageList = chatMessageMapper.selectList(Wrappers.<AiChatMessage>lambdaQuery()
                .eq(AiChatMessage::getConversationId, conversationId)
                .exists("select 1 from ai_chat_message reply_user"
                                + " where reply_user.id = ai_chat_message.reply_id"
                                + " and reply_user.conversation_id = ai_chat_message.conversation_id"
                                + " and reply_user.type = {0}"
                                + " and reply_user.content is not null"
                                + " and reply_user.content <> ''",
                        MessageType.USER.getValue())
                .eq(AiChatMessage::getType, MessageType.ASSISTANT.getValue())
                .isNotNull(AiChatMessage::getReplyId)
                // 用户消息没有流状态：仅助手消息需判定"有内容"（流式中/失败/空中断不入上下文）
                .and(content -> content.eq(AiChatMessage::getFlowStatus, FlowStatus.COMPLETED.getValue())
                        .or(interrupted -> interrupted.eq(AiChatMessage::getFlowStatus, FlowStatus.ABORTED.getValue())
                                .isNotNull(AiChatMessage::getContent)
                                .ne(AiChatMessage::getContent, "")))
                .orderByDesc(AiChatMessage::getCreateTime)
                .orderByDesc(AiChatMessage::getId)
                // 每轮固定消耗一行（助手消息）：取 rounds 行即上限，多取 1 行用于丢弃窗口头部不完整的轮次
                .last("limit " + (rounds + 1)));
        if (messageList.isEmpty()) {
            return List.of();
        }
        Collections.reverse(messageList);
        return this.toRounds(messageList, rounds);
    }

    /**
     * 将助手消息序列组装为完整轮次
     *
     * @param assistantMessages 窗口内助手消息（按创建时间正序）
     * @param rounds            最大轮次数量
     * @return 完整的对话轮次列表（按时间正序）
     */
    private List<ChatMemoryRound<AiChatMessage>> toRounds(List<AiChatMessage> assistantMessages, Integer rounds) {
        // 窗口头部可能残留不完整轮次（其用户消息落在窗口之外），丢弃后仅保留最近 rounds 轮
        int fromIndex = Math.max(assistantMessages.size() - rounds, 0);
        List<AiChatMessage> windowMessages = assistantMessages.subList(fromIndex, assistantMessages.size());
        // 按回复编号批量回查用户消息：一次查询覆盖窗口内所有轮次，避免逐轮查询
        List<Long> userIds = windowMessages.stream().map(AiChatMessage::getReplyId).distinct().toList();
        Map<Long, AiChatMessage> userMessageMap = chatMessageMapper.selectList(Wrappers.<AiChatMessage>lambdaQuery()
                        .in(AiChatMessage::getId, userIds)
                        .eq(AiChatMessage::getType, MessageType.USER.getValue()))
                .stream()
                .collect(Collectors.toMap(AiChatMessage::getId, Function.identity(), (existing, replacement) -> existing));
        List<ChatMemoryRound<AiChatMessage>> roundList = new ArrayList<>(windowMessages.size());
        for (AiChatMessage assistant : windowMessages) {
            AiChatMessage user = userMessageMap.get(assistant.getReplyId());
            if (user == null) {
                // 取数已保证用户消息存在，此处仅防御并发删除
                continue;
            }
            roundList.add(new ChatMemoryRound<>(user, assistant));
        }
        return roundList;
    }

}
