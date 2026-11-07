package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.encrypt.annotation.EncryptField;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 密钥表 ai_api_key
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_api_key")
public class AiApiKey extends BaseEntity {

    /**
     * 密钥ID
     */
    @TableId(value = "key_id")
    private Long keyId;

    /**
     * 厂商ID
     */
    private Long providerId;

    /**
     * 密钥名称
     */
    private String keyName;

    /**
     * 访问密钥
     * <p>
     * 开启 mybatis-encryptor 后自动加解密，关闭时为明文。
     */
    @EncryptField
    private String apiKey;

    /**
     * 状态（0正常 1停用）
     */
    private String status;

    /**
     * 备注
     */
    private String remark;

}
