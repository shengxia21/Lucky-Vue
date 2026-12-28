package com.lucky.common.agent.tool;

import com.lucky.common.agent.constant.ToolTypes;

/**
 * 工具定义
 * <p>
 * 执行原语只需要「编码、名称、接入方式、参数定义、调用配置」五件事，
 * 与持久化实体解耦后，任何项目都可以用自己的表、配置中心或代码构建工具。
 *
 * @param code         工具编码，模型可见的函数名
 * @param name         工具名称
 * @param type         接入方式，取值见 {@link ToolTypes}
 * @param description  工具描述，直接影响模型调用准确率
 * @param paramsSchema 参数定义（简化 JSON 数组）
 * @param config       调用配置，格式由各执行器约定
 * @author lucky
 */
public record ToolDefinition(
    String code,
    String name,
    String type,
    String description,
    String paramsSchema,
    String config
) {

}
