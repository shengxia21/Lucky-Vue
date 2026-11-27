package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiResourceGrant;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 资源授权视图对象 ai_resource_grant
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiResourceGrant.class)
public class AiResourceGrantVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 授权ID
     */
    private Long grantId;

    /**
     * 资源类型（model/agent/kb）
     */
    private String resourceType;

    /**
     * 资源ID
     */
    private Long resourceId;

    /**
     * 授权对象类型（role/user）
     */
    private String subjectType;

    /**
     * 授权对象ID，角色授权时为角色ID，用户授权时为用户ID
     */
    private Long subjectId;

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
