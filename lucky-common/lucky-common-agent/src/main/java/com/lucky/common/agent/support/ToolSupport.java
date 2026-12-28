package com.lucky.common.agent.support;

import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;

/**
 * 工具配置解析与文本处理的公共支撑
 * <p>
 * HTTP、本地与 MCP 三类工具执行器都要解析 JSON 配置、校验注入换行、按上限截断结果，
 * 原先各处各写一份 try/catch 与截断逻辑，提示文案与行为不完全一致。统一收口到这里：
 * 解析失败一律包装为带定位信息的业务异常，不回传底层异常细节。
 *
 * @author lucky
 */
public final class ToolSupport {

    /**
     * 结果超出上限时的截断标记
     */
    public static final String TRUNCATED_SUFFIX = "...(truncated)";

    private ToolSupport() {
    }

    /**
     * 解析 JSON 对象，非法格式包装为业务异常
     *
     * @param text         原始文本
     * @param errorMessage 解析失败时的提示
     * @return JSON 对象
     */
    public static JSONObject parseJsonObject(String text, String errorMessage) {
        try {
            return JSONUtil.parseObj(text);
        } catch (Exception e) {
            throw new ServiceException(errorMessage);
        }
    }

    /**
     * 解析 JSON 对象，空文本按空对象处理，非法格式包装为业务异常
     */
    public static JSONObject parseJsonObjectOrDefault(String text, String errorMessage) {
        return parseJsonObject(StringUtils.isBlank(text) ? "{}" : text, errorMessage);
    }

    /**
     * 解析 JSON 对象，失败返回 null 由调用方决定提示方式（例如把参数错误回传给模型）
     */
    public static JSONObject parseJsonObjectOrNull(String text) {
        try {
            return JSONUtil.parseObj(text);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 解析 JSON 数组，非法格式包装为业务异常
     */
    public static JSONArray parseJsonArray(String text, String errorMessage) {
        try {
            return JSONUtil.parseArray(text);
        } catch (Exception e) {
            throw new ServiceException(errorMessage);
        }
    }

    /**
     * 按上限截断工具结果并追加截断标记，null 按空字符串处理
     */
    public static String truncateResult(String value, int maxLength) {
        if (value == null) {
            return "";
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength) + TRUNCATED_SUFFIX;
    }

    /**
     * 校验文本不含回车、换行与空字符，防止请求头或配置值被注入额外内容
     *
     * @param value        待校验文本，可为空
     * @param errorMessage 命中非法字符时的提示
     */
    public static void assertNoLineBreak(String value, String errorMessage) {
        if (value != null && (value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\0') >= 0)) {
            throw new ServiceException(errorMessage);
        }
    }

}
