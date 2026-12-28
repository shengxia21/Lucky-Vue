package com.lucky.ai.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 文档解析状态
 * <p>
 * 与字典 {@code ai_doc_parse_status} 一一对应：字典负责前端标签展示，
 * 枚举负责写入取值，避免 裸字符串 散落在索引流程里。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum DocParseStatus implements DictEnum {

    /**
     * 待解析
     */
    PENDING("0", "待解析"),

    /**
     * 解析中
     */
    PARSING("1", "解析中"),

    /**
     * 已就绪，解析完成可检索
     */
    READY("2", "已就绪"),

    /**
     * 解析失败
     */
    FAILED("3", "失败");

    private final String code;

    private final String label;

    /**
     * 按编码解析解析状态，未知编码返回 null 交由调用方决策
     *
     * @param code 字典取值
     * @return 解析状态，未知时返回 null
     */
    public static DocParseStatus ofNullable(String code) {
        return EnumUtils.ofNullable(DocParseStatus.class, code);
    }

}
