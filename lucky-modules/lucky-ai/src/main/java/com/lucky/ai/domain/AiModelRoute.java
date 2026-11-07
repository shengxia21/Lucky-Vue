package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 模型路由表 ai_model_route
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_model_route")
public class AiModelRoute extends BaseEntity {

    /**
     * 路由ID
     */
    @TableId(value = "route_id")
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
     * 备用模型ID，英文逗号分隔
     */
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
