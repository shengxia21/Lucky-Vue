package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiModelRoute;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 模型路由视图对象 ai_model_route
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiModelRoute.class)
public class AiModelRouteVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 路由ID
     */
    private Long routeId;

    /**
     * 场景标识
     */
    private String scene;

    /**
     * 场景名称
     */
    private String sceneName;

    /**
     * 主模型ID
     */
    private Long primaryModelId;

    /**
     * 主模型名称
     */
    private String primaryModelName;

    /**
     * 备用模型ID，英文逗号分隔
     */
    private String fallbackModelIds;

    /**
     * 备用模型名称，英文逗号分隔
     */
    private String fallbackModelNames;

    /**
     * 状态（0正常 1停用）
     */
    private String status;

    /**
     * 备注
     */
    private String remark;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
