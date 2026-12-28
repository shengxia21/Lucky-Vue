package com.lucky.ai.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.util.Locale;

/**
 * 运营概览的流量口径
 * <p>
 * 指标默认只统计生产流量、排除评测调用；支持只查看评测或查看全部。
 * 调用日志统计与概览页共用这一套口径，取值与筛选 SQL 的判定保持一致。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum TrafficSource implements DictEnum {

    /**
     * 生产流量，排除评测调用
     */
    PROD("prod", "生产流量"),

    /**
     * 仅评测流量
     */
    EVAL("eval", "评测流量"),

    /**
     * 全部流量
     */
    ALL("all", "全部流量");

    private final String code;

    private final String label;

    /**
     * 归一化流量口径：缺省、大小写差异或未知取值统一按生产流量处理
     *
     * @param source 外部传入的流量口径
     * @return 归一化后的流量口径
     */
    public static TrafficSource resolve(String source) {
        if (source == null || source.isBlank()) {
            return PROD;
        }
        TrafficSource value = EnumUtils.ofNullable(TrafficSource.class, source.trim().toLowerCase(Locale.ROOT));
        return value == null ? PROD : value;
    }

}
