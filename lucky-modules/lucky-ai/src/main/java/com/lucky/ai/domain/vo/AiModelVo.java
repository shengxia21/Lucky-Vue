package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiModel;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 模型视图对象 ai_model
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiModel.class)
public class AiModelVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 模型ID
     */
    private Long modelId;

    /**
     * 厂商ID
     */
    private Long providerId;

    /**
     * 厂商名称
     */
    private String providerName;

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

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 当前账号是否获得了该模型的使用授权
     * <p>
     * 管理列表不按授权过滤，授权只约束使用面。把结论随行带出来，
     * 页面才能区分「能配置但没被授权使用」的模型。仅管理列表回填，使用面接口不返回该字段。
     */
    private Boolean granted;

}
