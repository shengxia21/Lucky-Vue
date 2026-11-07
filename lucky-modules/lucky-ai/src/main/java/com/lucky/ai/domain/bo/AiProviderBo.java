package com.lucky.ai.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import com.lucky.ai.domain.AiProvider;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 厂商业务对象 ai_provider
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiProvider.class, reverseConvertGenerate = false)
public class AiProviderBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 厂商ID
     */
    private Long providerId;

    /**
     * 厂商编码
     */
    @NotBlank(message = "厂商编码不能为空")
    @Size(max = 64, message = "厂商编码不能超过{max}个字符")
    private String providerCode;

    /**
     * 厂商名称
     */
    @NotBlank(message = "厂商名称不能为空")
    @Size(max = 64, message = "厂商名称不能超过{max}个字符")
    private String providerName;

    /**
     * 接口地址
     */
    @NotBlank(message = "接口地址不能为空")
    @Size(max = 255, message = "接口地址不能超过{max}个字符")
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
