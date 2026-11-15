package com.lucky.ai.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 工具接入方式
 * <p>
 * 与字典 {@code ai_tool_type} 一一对应：字典负责前端下拉与标签展示，枚举负责后端分派执行器，
 * 业务代码里不再出现 {@code "http"} 这类裸字符串。
 * <p>
 * 新增取值时必须同时改字典脚本并补上对应执行器，否则会出现前端选得出来、后端跑不起来的情况。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum ToolType {

    /**
     * 通过 HTTP 调用外部接口
     */
    HTTP("http", "HTTP 接口"),

    /**
     * 本地 Bean 方法
     */
    LOCAL("local", "本地方法"),

    /**
     * MCP 服务提供的工具
     */
    MCP("mcp", "MCP 工具");

    private final String code;

    private final String label;

    /**
     * 解析取值，非法值返回 null 交由调用方决策
     * <p>
     * 读取历史数据时应使用本方法：遇到未知类型由调用方决定放行还是拒绝，
     * 不能因为解析失败就默认按 HTTP 处理。
     *
     * @param code 字典取值
     * @return 工具接入方式，未知时返回 null
     */
    public static ToolType ofNullable(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (ToolType type : values()) {
            if (type.code.equals(code)) {
                return type;
            }
        }
        return null;
    }

    /**
     * 判断给定取值是否属于当前类型
     *
     * @param code 字典取值
     * @return 是否匹配
     */
    public boolean is(String code) {
        return this.code.equals(code);
    }

}
