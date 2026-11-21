package com.lucky.ai.domain.vo;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiApiKey;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 密钥视图对象 ai_api_key
 * <p>
 * 出于安全考虑不返回密钥明文，仅返回脱敏后的展示值。
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiApiKey.class)
public class AiApiKeyVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 密钥ID
     */
    private Long keyId;

    /**
     * 厂商ID
     */
    private Long providerId;

    /**
     * 厂商名称
     */
    private String providerName;

    /**
     * 密钥名称
     */
    private String keyName;

    /**
     * 密钥明文，仅用于服务端脱敏计算，不返回前端
     */
    @JsonIgnore
    @JsonProperty
    private String apiKey;

    /**
     * 脱敏后的密钥，仅用于展示
     */
    private String maskedKey;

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
