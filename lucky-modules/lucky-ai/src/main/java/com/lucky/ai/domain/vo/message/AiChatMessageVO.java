package com.lucky.ai.domain.vo.message;

import com.lucky.ai.domain.AiChatMessage;
import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 聊天消息响应VO
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiChatMessage.class)
public class AiChatMessageVO {

    /**
     * 编号
     */
    private Long id;

    /**
     * 回复消息编号
     */
    private Long replyId;

    /**
     * 提供商
     */
    private String provider;

    /**
     * 模型标志
     */
    private String model;

    /**
     * 消息类型
     */
    private String type;

    /**
     * 系统消息
     */
    private String systemMessage;

    /**
     * 聊天内容
     */
    private String content;

    /**
     * 推理内容
     */
    private String reasoningContent;

    /**
     * 消息流状态（streaming 生成中 / completed 已完成 / failed 已失败 / aborted 已中断）
     */
    private String flowStatus;

    /**
     * 失败原因（flow_status=failed 时有值）
     */
    private String errorMessage;

    /**
     * 生成完成时间（与创建时间配合供前端计算生成耗时）
     */
    private LocalDateTime finishTime;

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
     * 知识库段落编号数组
     */
    private List<Long> segmentIds;

    /**
     * 知识库段落数组
     */
    private List<KnowledgeSegment> segments;

    /**
     * 附件 URL 数组
     */
    private List<String> attachmentUrls;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 知识库段落
     */
    @Data
    public static class KnowledgeSegment {

        /**
         * 段落编号
         */
        private Long id;

        /**
         * 切片内容
         */
        private String content;

        /**
         * 文档编号
         */
        private Long documentId;

        /**
         * 文档名称
         */
        private String documentName;

    }

}