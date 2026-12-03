package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * AI 模型表 ai_model
 * <p>
 * 对话参数与向量维度是互斥的：同一行只应保留其类型用得上的字段。
 * 这几个字段统一声明 ALWAYS，服务层按类型置空后才能真的写回 NULL；
 * 默认的 NOT_NULL 策略会跳过 null，切换类型后库里的旧值将一直保留。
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
     * 上下文长度（对话模型专用，向量模型保存时置空）
     */
    @TableField(insertStrategy = FieldStrategy.ALWAYS, updateStrategy = FieldStrategy.ALWAYS)
    private Integer contextWindow;

    /**
     * 支持流式（0否 1是，对话模型专用，向量模型保存时置空）
     */
    @TableField(insertStrategy = FieldStrategy.ALWAYS, updateStrategy = FieldStrategy.ALWAYS)
    private String supportStream;

    /**
     * 支持工具调用（0否 1是，对话模型专用，向量模型保存时置空）
     */
    @TableField(insertStrategy = FieldStrategy.ALWAYS, updateStrategy = FieldStrategy.ALWAYS)
    private String supportTool;

    /**
     * 支持多模态（0否 1是，对话模型专用，向量模型保存时置空）
     */
    @TableField(insertStrategy = FieldStrategy.ALWAYS, updateStrategy = FieldStrategy.ALWAYS)
    private String supportVision;

    /**
     * 默认温度（对话模型专用，向量模型保存时置空）
     */
    @TableField(insertStrategy = FieldStrategy.ALWAYS, updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal temperature;

    /**
     * 最大输出Token（对话模型专用，向量模型保存时置空）
     */
    @TableField(insertStrategy = FieldStrategy.ALWAYS, updateStrategy = FieldStrategy.ALWAYS)
    private Integer maxTokens;

    /**
     * 向量维度（embedding 模型专用，其它类型保存时置空）
     */
    @TableField(insertStrategy = FieldStrategy.ALWAYS, updateStrategy = FieldStrategy.ALWAYS)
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
