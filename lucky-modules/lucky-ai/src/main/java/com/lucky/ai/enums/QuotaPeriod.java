package com.lucky.ai.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 配额统计周期
 * <p>
 * 与字典 {@code ai_quota_period} 对应。采用「懒重置」而不是定时任务：
 * 读取配额时若 {@code resetTime} 已过期，就地清零并把重置点推到下个周期。
 * 这样即使定时任务漏跑，额度也不会长期不恢复。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum QuotaPeriod {

    /**
     * 每日零点重置
     */
    DAILY("daily", "每日") {
        @Override
        public LocalDateTime nextResetTime(LocalDateTime now) {
            return now.toLocalDate().plusDays(1).atStartOfDay();
        }
    },

    /**
     * 每月一号零点重置
     */
    MONTHLY("monthly", "每月") {
        @Override
        public LocalDateTime nextResetTime(LocalDateTime now) {
            return LocalDate.of(now.getYear(), now.getMonth(), 1).plusMonths(1).atStartOfDay();
        }
    };

    private final String code;

    private final String label;

    /**
     * 计算下一个重置时间
     *
     * @param now 当前时间
     */
    public abstract LocalDateTime nextResetTime(LocalDateTime now);

    public static QuotaPeriod ofNullable(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (QuotaPeriod period : values()) {
            if (period.code.equals(code)) {
                return period;
            }
        }
        return null;
    }

    public boolean is(String code) {
        return this.code.equals(code);
    }

}
