package com.lucky.ai.agent.assemble;

/**
 * 工具参数定义
 * <p>
 * 平台不直接暴露完整 JSON Schema 给运营编辑，而是用这个精简结构描述参数，
 * 由 {@link ToolSpecBuilder} 转换成模型所需的 JSON Schema。
 *
 * @param name        参数名
 * @param type        string / integer / number / boolean / array
 * @param description 参数说明，直接影响模型填参准确率
 * @param required    是否必填
 * @author lucky
 */
public record ToolParameter(String name, String type, String description, boolean required) {

}
