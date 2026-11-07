package com.lucky.ai.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import com.lucky.ai.domain.AiModelRoute;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 模型路由业务对象 ai_model_route
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiModelRoute.class, reverseConvertGenerate = false)
public class AiModelRouteBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 路由ID
     */
    private Long routeId;

    /**
     * 场景标识
     */
    @NotBlank(message = "场景标识不能为空")
    @Size(max = 64, message = "场景标识不能超过{max}个字符")
    private String scene;

    /**
     * 场景名称
     */
    @Size(max = 128, message = "场景名称不能超过{max}个字符")
    private String sceneName;

    /**
     * 主模型ID
     */
    @NotNull(message = "主模型不能为空")
    private Long primaryModelId;

    /**
     * 备用模型ID，英文逗号分隔
     */
    @Size(max = 500, message = "备用模型配置过长")
    private String fallbackModelIds;

    /**
     * 状态（0正常 1停用）
     */
    private String status;

    /**
     * 备注
     */
    private String remark;

}
