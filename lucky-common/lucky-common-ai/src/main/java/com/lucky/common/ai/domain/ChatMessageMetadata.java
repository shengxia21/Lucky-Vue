package com.lucky.common.ai.domain;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 聊天消息元数据
 *
 * @author lucky
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatMessageMetadata {

    /**
     * 编号
     */
    private String id;

    /**
     * 回复消息编号
     */
    private String replyId;

    /**
     * 提供商
     */
    private String provider;

    /**
     * 模型标志
     */
    private String model;

    /**
     * 提示词 Token 数量
     */
    private Integer promptTokens;

    /**
     * 生成 Token 数量
     */
    private Integer completionTokens;

    /**
     * 总 Token 数量
     */
    private Integer totalTokens;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
