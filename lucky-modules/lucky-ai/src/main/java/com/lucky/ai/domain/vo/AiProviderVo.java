package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiProvider;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 厂商视图对象 ai_provider
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiProvider.class)
public class AiProviderVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 厂商ID
     */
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

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
