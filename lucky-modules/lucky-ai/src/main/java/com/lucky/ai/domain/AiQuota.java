package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.lucky.common.mybatis.core.domain.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 配额 ai_quota
 *
 * @author lucky
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("ai_quota")
public class AiQuota extends BaseEntity {

    /**
     * 配额ID
     */
    @TableId(value = "quota_id")
    private Long quotaId;

    /**
     * 主体类型（global/dept/user）
     */
    private String subjectType;

    /**
     * 主体ID，全局为0
     */
    private Long subjectId;

    /**
     * 周期（daily/monthly）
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
     * 已用Token
     */
    private Long usedTokens;

    /**
     * 已用金额（元）
     */
    private BigDecimal usedCost;

    /**
     * 下次重置时间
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

}
