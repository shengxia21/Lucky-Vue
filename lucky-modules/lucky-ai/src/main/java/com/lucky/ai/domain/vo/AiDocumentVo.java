package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiDocument;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 文档视图对象 ai_document
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiDocument.class)
public class AiDocumentVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 文档ID
     */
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
     * 文件类型（扩展名，如 pdf、docx）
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
     * 解析状态（0待解析 1解析中 2已就绪 3失败）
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

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
