package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 厂商表 ai_provider
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_provider")
public class AiProvider extends BaseEntity {

    /**
     * 厂商ID
     */
    @TableId(value = "provider_id")
    private Long providerId;

    /**
     * 厂商编码
     */
    private String providerCode;

    /**
     * 厂商名称
     */
    private String providerName;

    /**
     * 接口地址
     */
    private String baseUrl;

    /**
     * 协议类型
     */
    private String protocol;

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
