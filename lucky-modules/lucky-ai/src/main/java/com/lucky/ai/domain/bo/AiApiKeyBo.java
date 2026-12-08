package com.lucky.ai.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import com.lucky.ai.domain.AiApiKey;
import com.lucky.common.core.validate.AddGroup;
import com.lucky.common.core.validate.EditGroup;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 密钥业务对象 ai_api_key
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiApiKey.class, reverseConvertGenerate = false)
public class AiApiKeyBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 密钥ID
     */
    @NotNull(message = "密钥ID不能为空", groups = EditGroup.class)
    private Long keyId;

    /**
     * 厂商ID
     */
    @NotNull(message = "厂商不能为空", groups = {AddGroup.class, EditGroup.class})
    private Long providerId;

    /**
     * 密钥名称
     */
    @NotBlank(message = "密钥名称不能为空", groups = {AddGroup.class, EditGroup.class})
    @Size(max = 128, message = "密钥名称不能超过{max}个字符", groups = {AddGroup.class, EditGroup.class})
    private String keyName;

    /**
     * 访问密钥
     * <p>
     * 修改时留空表示保持原值不变。
     */
    @Size(max = 512, message = "密钥长度不能超过{max}个字符", groups = {AddGroup.class, EditGroup.class})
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
