package com.lucky.ai.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import com.lucky.ai.domain.AiModel;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * AI 模型业务对象 ai_model
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiModel.class, reverseConvertGenerate = false)
public class AiModelBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 模型ID
     */
    private Long modelId;

    /**
     * 厂商ID
     */
    @NotNull(message = "厂商不能为空")
    private Long providerId;

    /**
     * 显示名称
     */
    @NotBlank(message = "模型名称不能为空")
    @Size(max = 128, message = "模型名称不能超过{max}个字符")
    private String modelName;

    /**
     * 模型标识
     */
    @NotBlank(message = "模型标识不能为空")
    @Size(max = 128, message = "模型标识不能超过{max}个字符")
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
