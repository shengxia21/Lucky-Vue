package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * AI 模型表 ai_model
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_model")
public class AiModel extends BaseEntity {

    /**
     * 模型ID
     */
    @TableId(value = "model_id")
    private Long modelId;

    /**
     * 厂商ID
     */
    private Long providerId;

    /**
     * 显示名称
     */
    private String modelName;

    /**
     * 模型标识
     */
    private String modelKey;

    /**
     * 类型（chat/embedding/rerank/image）
     */
    private String modelType;

    /**
     * 上下文长度
     */
    private Integer contextWindow;

    /**
     * 支持流式（0否 1是）
     */
    private String supportStream;

    /**
     * 支持工具调用（0否 1是）
     */
    private String supportTool;

    /**
     * 支持多模态（0否 1是）
     */
    private String supportVision;

    /**
     * 默认温度
     */
    private BigDecimal temperature;

    /**
     * 最大输出Token
     */
    private Integer maxTokens;

    /**
     * 向量维度（embedding 模型专用）
     */
    private Integer dimension;

    /**
     * 输入价格（元/千Token）
     */
    private BigDecimal inputPrice;

    /**
     * 输出价格（元/千Token）
     */
    private BigDecimal outputPrice;

    /**
     * 状态（0正常 1停用）
     */
    private String status;

    /**
     * 排序
     */
    private Integer sortOrder;

    /**
     * 备注
     */
    private String remark;

}
