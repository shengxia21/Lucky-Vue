package com.lucky.ai.domain.dto;

import com.lucky.ai.api.AiScenes;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * RAG 问答请求
 *
 * @author lucky
 */
@Data
public class RagRequest implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 单轮问题字符数上限
     */
    public static final int MAX_QUESTION_LENGTH = 4000;

    /**
     * 问题
     */
    @NotBlank(message = "问题不能为空")
    @Size(max = MAX_QUESTION_LENGTH, message = "问题不能超过{max}个字符")
    private String question;

    /**
     * 指定知识库，为空时检索全部可见知识库
     */
    private Long kbId;

    /**
     * 召回条数，为空时使用默认值
     */
    private Integer topK;

    /**
     * 业务场景，用于选择对话模型
     */
    private String scene = AiScenes.RAG;

}
