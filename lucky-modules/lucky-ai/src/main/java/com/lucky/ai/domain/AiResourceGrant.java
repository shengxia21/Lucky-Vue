package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 资源授权 ai_resource_grant
 * <p>
 * 与 {@code sys_role_menu} 并行：菜单权限控制功能入口，本表控制具体资源的使用范围。
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_resource_grant")
public class AiResourceGrant extends BaseEntity {

    /**
     * 授权ID
     */
    @TableId(value = "grant_id")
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
     * 授权对象ID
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

}
