package com.lucky.ai.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 模型连通性测试结果
 *
 * @author lucky
 */
@Data
public class AiModelTestVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 模型ID
     */
    private Long modelId;

    /**
     * 模型标识
     */
    private String modelKey;

    /**
     * 模型回复正文，可能为空字符串
     */
    private String content;

    /**
     * 输入 Token
     */
    private Integer promptTokens;

    /**
     * 输出 Token
     */
    private Integer completionTokens;

    /**
     * 调用耗时（毫秒）
     */
    private Long latencyMs;

    /**
     * 结束原因，如 STOP、LENGTH
     */
    private String finishReason;

    /**
     * 向量模型实际返回的向量维度，仅 embedding 模型返回
     */
    private Integer vectorDimension;

    /**
     * 模型配置的向量维度，用于与实际返回值比对，仅 embedding 模型返回
     */
    private Integer expectedDimension;

}
