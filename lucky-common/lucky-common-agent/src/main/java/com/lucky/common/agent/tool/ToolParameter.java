package com.lucky.common.agent.tool;

/**
 * 工具参数定义
 *
 * @param name        参数名
 * @param type        参数类型
 * @param description 参数描述
 * @param required    是否必填
 * @author lucky
 */
public record ToolParameter(String name, String type, String description, boolean required) {

}
