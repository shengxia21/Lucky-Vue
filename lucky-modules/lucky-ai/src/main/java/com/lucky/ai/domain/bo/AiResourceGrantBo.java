package com.lucky.ai.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import com.lucky.ai.domain.AiResourceGrant;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 资源授权业务对象 ai_resource_grant
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiResourceGrant.class, reverseConvertGenerate = false)
public class AiResourceGrantBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 授权ID
     */
    private Long grantId;

    /**
     * 资源类型（model/agent/kb）
     */
    @NotBlank(message = "资源类型不能为空")
    private String resourceType;

    /**
     * 资源ID
     */
    @NotNull(message = "资源ID不能为空")
    private Long resourceId;

    /**
     * 授权对象类型（role/user）
     */
    @NotBlank(message = "授权对象类型不能为空")
    private String subjectType;

    /**
     * 授权对象ID，角色授权时为角色ID，用户授权时为用户ID
     */
    @NotNull(message = "授权对象ID不能为空")
    private Long subjectId;

    /**
     * 状态（0正常 1停用）
     */
    private String status;

    /**
     * 备注
     */
    private String remark;

}
