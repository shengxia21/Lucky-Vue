package com.lucky.common.agent.tool;

import com.lucky.common.agent.support.ToolSupport;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;

import java.util.ArrayList;
import java.util.List;

/**
 * 工具规格构建器
 * <p>
 * 把数据库里的精简参数定义转换成模型可识别的 JSON Schema。
 * 参数描述写得越清楚，模型填参越准，因此描述是必填项而非可选项。
 *
 * @author lucky
 */
public final class ToolSpecBuilder {

    private ToolSpecBuilder() {
    }

    /**
     * 构建工具规格
     *
     * @param tool 工具定义
     */
    public static ToolSpecification build(ToolDefinition tool) {
        JsonObjectSchema.Builder schemaBuilder = JsonObjectSchema.builder();
        List<String> required = new ArrayList<>();

        for (ToolParameter parameter : parseParameters(tool.paramsSchema())) {
            String name = parameter.name();
            String desc = parameter.description() == null ? "" : parameter.description();
            switch (parameter.type() == null ? "string" : parameter.type()) {
                case "integer" -> schemaBuilder.addIntegerProperty(name, desc);
                case "number" -> schemaBuilder.addNumberProperty(name, desc);
                case "boolean" -> schemaBuilder.addBooleanProperty(name, desc);
                case "array" -> schemaBuilder.addStringProperty(name, desc + "（JSON 数组字符串）");
                default -> schemaBuilder.addStringProperty(name, desc);
            }
            if (parameter.required()) {
                required.add(name);
            }
        }
        if (!required.isEmpty()) {
            schemaBuilder.required(required.toArray(new String[0]));
        }

        return ToolSpecification.builder()
            .name(tool.code())
            .description(tool.description())
            .parameters(schemaBuilder.build())
            .build();
    }

    /**
     * 解析参数定义
     * <p>
     * 兼容空值与非法格式：解析失败时按无参工具处理，避免一个配置错误导致整个 Agent 不可用。
     *
     * @param paramsSchema 简化 JSON 数组
     */
    public static List<ToolParameter> parseParameters(String paramsSchema) {
        if (StringUtils.isBlank(paramsSchema)) {
            return List.of();
        }
        List<ToolParameter> parameters = new ArrayList<>();
        try {
            JSONArray array = ToolSupport.parseJsonArray(paramsSchema, "工具参数定义格式非法，应为 JSON 数组");
            for (Object item : array) {
                JSONObject json = (JSONObject) item;
                String name = json.getStr("name");
                if (StringUtils.isBlank(name)) {
                    continue;
                }
                parameters.add(new ToolParameter(
                    name,
                    json.getStr("type", "string"),
                    json.getStr("description", ""),
                    json.getBool("required", false)
                ));
            }
        } catch (ServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new ServiceException("工具参数定义格式非法，应为 JSON 数组");
        }
        return parameters;
    }

}
