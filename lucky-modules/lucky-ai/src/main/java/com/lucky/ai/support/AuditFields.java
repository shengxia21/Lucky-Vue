package com.lucky.ai.support;

/**
 * 审计与落库文本截断
 * <p>
 * 调用日志错误信息、工具调用名称与结果、文档解析错误、评测明细等字段都有列宽限制，
 * 原先每个服务各写一份截断逻辑，省略号、空值与空白的处理各不相同。统一到这里：
 * 写入数据库的字段一律按列宽截断，避免超长导致整条记录插入失败、调用记录随之丢失。
 *
 * @author lucky
 */
public final class AuditFields {

    /**
     * 调用日志、文档解析等错误信息字段的列宽
     */
    public static final int ERROR_MSG_MAX_LENGTH = 1000;

    /**
     * 工具调用记录里工具名称的列宽
     */
    public static final int TOOL_NAME_MAX_LENGTH = 128;

    private AuditFields() {
    }

    /**
     * 超长截断：超过上限时保留前 {@code maxLength} 个字符并追加后缀，null 原样返回
     *
     * @param value     原始文本
     * @param maxLength 保留的最大字符数
     * @param suffix    截断后缀，可为空
     * @return 截断后的文本
     */
    public static String truncate(String value, int maxLength, String suffix) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, Math.max(0, maxLength)) + (suffix == null ? "" : suffix);
    }

    /**
     * 按数据库列宽截断：总长度不超过列宽，截断处用省略号标记
     *
     * @param value        原始文本
     * @param columnLength 列宽
     * @return 截断后的文本
     */
    public static String truncateToColumn(String value, int columnLength) {
        if (value == null || value.length() <= columnLength) {
            return value;
        }
        return value.substring(0, Math.max(0, columnLength - 3)) + "...";
    }

}
