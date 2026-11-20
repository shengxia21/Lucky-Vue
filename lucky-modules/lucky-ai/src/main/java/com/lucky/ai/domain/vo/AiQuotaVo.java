package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiQuota;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 配额视图对象 ai_quota
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiQuota.class)
public class AiQuotaVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 配额ID
     */
    private Long quotaId;

    /**
     * 主体类型（global/dept/user）
     */
    private String subjectType;

    /**
     * 主体ID，全局配额固定为0
     */
    private Long subjectId;

    /**
     * 主体名称，便于页面直接展示
     */
    private String subjectName;

    /**
     * 统计周期（daily/monthly）
     */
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
     * 本周期已用Token
     */
    private Long usedTokens;

    /**
     * 本周期已用金额（元）
     */
    private BigDecimal usedCost;

    /**
     * 下次重置时间，到期后已用量自动清零
     */
    private LocalDateTime resetTime;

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
