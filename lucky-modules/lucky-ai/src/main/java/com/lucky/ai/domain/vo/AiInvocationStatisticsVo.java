package com.lucky.ai.domain.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * AI 调用统计汇总
 * <p>
 * 原先统计数据用 {@code Map<String, Object>} 承载，键名靠字符串约定，
 * 汇总、概览与前端三处各写一遍取值逻辑，改键名没有编译期保护。改为强类型对象，
 * 字段名与前端约定的返回结构保持一致。
 *
 * @author lucky
 */
@Data
public class AiInvocationStatisticsVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 调用总数
     */
    private Long total;

    /**
     * 成功数
     */
    private Long successCount;

    /**
     * 失败数
     */
    private Long failCount;

    /**
     * Token 合计
     */
    private Long totalTokens;

    /**
     * 成本合计（元）
     */
    private BigDecimal totalCost;

    /**
     * 平均耗时（毫秒）
     */
    private Long avgLatency;

}
