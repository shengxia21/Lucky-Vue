package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 知识库文档 ai_document
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_document")
public class AiDocument extends BaseEntity {

    /**
     * 文档ID
     */
    @TableId(value = "doc_id")
    private Long docId;

    /**
     * 知识库ID
     */
    private Long kbId;

    /**
     * 文档名称
     */
    private String docName;

    /**
     * 文件类型
     */
    private String fileType;

    /**
     * 文件大小（字节）
     */
    private Long fileSize;

    /**
     * 对象存储ID
     */
    private Long ossId;

    /**
     * 本地存储路径
     */
    private String storagePath;

    /**
     * 解析状态（0待解析 1解析中 2成功 3失败）
     */
    private String parseStatus;

    /**
     * 分片数量
     */
    private Integer chunkCount;

    /**
     * 字符数量
     */
    private Integer charCount;

    /**
     * 失败原因
     */
    private String errorMsg;

    /**
     * 备注
     */
    private String remark;

}
