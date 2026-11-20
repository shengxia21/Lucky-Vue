package com.lucky.ai.domain.bo;

import io.github.linpeilie.annotations.AutoMapper;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import com.lucky.ai.domain.AiQuota;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * AI 配额业务对象 ai_quota
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiQuota.class, reverseConvertGenerate = false)
public class AiQuotaBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 配额ID
     */
    private Long quotaId;

    /**
     * 主体类型（global/dept/user）
     */
    @NotBlank(message = "主体类型不能为空")
    private String subjectType;

    /**
     * 主体ID，全局配额固定为0，部门/用户配额传对应ID
     */
    private Long subjectId;

    /**
     * 统计周期（daily/monthly）
     */
    @NotBlank(message = "统计周期不能为空")
    private String period;

    /**
     * Token限额，0表示不限
     */
    private Long tokenLimit;

    /**
     * 金额限额（元），0表示不限
     */
    private BigDecimal costLimit;

    /**
     * 状态（0正常 1停用）
     */
    private String status;

    /**
     * 备注
     */
    private String remark;

}
