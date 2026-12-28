package com.lucky.ai.support;

import com.lucky.common.core.utils.StringUtils;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;

/**
 * 逗号分隔文本解析
 * <p>
 * 工具ID、知识库ID、期望文档ID、备用模型ID与关键词都用逗号分隔存在单个字段上，
 * 原先各处各写一套解析，对空白项与非法数字的处理不一致。这里收敛为统一入口：
 * 空白项直接跳过，非法数字记录告警后跳过，不让一个脏值拖垮整份配置或整批评测。
 *
 * @author lucky
 */
@Slf4j
public final class TextParsers {

    private static final String COMMA = ",";

    private TextParsers() {
    }

    /**
     * 解析逗号分隔的数字ID列表
     *
     * @param csv 逗号分隔的ID文本，可为空
     * @return ID列表，未配置或全部非法时返回空集合
     */
    public static List<Long> parseLongList(String csv) {
        if (StringUtils.isBlank(csv)) {
            return List.of();
        }
        List<Long> result = new ArrayList<>();
        for (String item : csv.split(COMMA)) {
            String trimmed = item.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                result.add(Long.parseLong(trimmed));
            } catch (NumberFormatException e) {
                log.warn("逗号分隔的数字格式非法，已忽略：{}", trimmed);
            }
        }
        return result;
    }

    /**
     * 按分隔符拆分文本并去除空白项
     *
     * @param value     原始文本，可为空
     * @param separator 分隔符（正则）
     * @return 去除首尾空白后的非空片段
     */
    public static List<String> splitCsv(String value, String separator) {
        if (StringUtils.isBlank(value)) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String item : value.split(separator)) {
            String trimmed = item.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

}
