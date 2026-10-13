package com.lucky.common.ai.chat.memory;

import java.util.List;

/**
 * 聊天记忆存储库接口（策略）
 *
 * @param <M> 消息实体类型（由业务模块提供，如数据库消息实体）
 * @author lucky
 */
public interface ChatMemoryStore<M> {

    /**
     * 成对保存用户消息与助手占位消息
     *
     * @param userMessage      用户消息
     * @param assistantMessage 助手占位消息
     * @return 保存后的一轮对话（含编号、回复编号与创建时间），供责任链后续处理器装配与终结回填使用
     */
    ChatMemoryRound<M> save(M userMessage, M assistantMessage);

    /**
     * 更新方法（用于助手占位消息的流状态推进与聚合内容回填）
     *
     * @param chatMessage 聊天消息（编号必填，仅携带需更新的字段）
     */
    void update(M chatMessage);

    /**
     * 查询最近 N 轮完整对话（用户消息 + 其助手回复，按用户消息创建时间正序：旧 → 新）
     *
     * @param conversationId 会话id
     * @param rounds         最大轮次数量
     * @return 完整的对话轮次列表（按时间正序，最新一轮在末尾）
     */
    List<ChatMemoryRound<M>> findRecentRounds(Long conversationId, Integer rounds);

    /**
     * 一轮对话：用户消息 + 其助手回复
     *
     * @param userMessage      用户消息
     * @param assistantMessage 助手回复
     */
    record ChatMemoryRound<M>(M userMessage, M assistantMessage) {

    }

}
