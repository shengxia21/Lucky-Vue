package com.lucky.common.ai.provider.image.adapter;

import cn.hutool.core.util.StrUtil;
import com.alibaba.dashscope.aigc.imagegeneration.*;
import com.alibaba.dashscope.exception.NoApiKeyException;
import com.alibaba.dashscope.exception.UploadFileException;
import com.alibaba.dashscope.protocol.Protocol;
import com.lucky.common.ai.param.ImageOptionsParam;
import com.lucky.common.core.utils.StringUtils;
import dev.langchain4j.data.image.Image;
import dev.langchain4j.model.image.ImageModel;
import dev.langchain4j.model.output.Response;

import java.net.URI;
import java.util.List;
import java.util.Map;

/**
 * DashScope 新一代图片生成模型（qwen-image 系列，image-generation 接口）
 *
 * @author lucky
 */
public class DashScopeImageGenerationModel implements ImageModel {

    /**
     * SDK 客户端（baseUrl 为空白时使用 SDK 默认基址；原生构造器传空串会拼出相对路径，不能直接透传）
     */
    private final ImageGeneration client;

    /**
     * API 密钥（任务型模型轮询取回结果时需再次携带）
     */
    private final String apiKey;

    private final String model;

    private final String size;

    private final Boolean promptExtend;

    private final String negativePrompt;

    private final Boolean enableInterleave;

    public DashScopeImageGenerationModel(String baseUrl, String apiKey, ImageOptionsParam optionsParam) {
        this.client = StringUtils.isNotBlank(baseUrl)
                ? new ImageGeneration(Protocol.HTTP.getValue(), baseUrl)
                : new ImageGeneration();
        this.apiKey = apiKey;
        this.model = optionsParam.getModel();
        // 宽高 → size（width*height），与 DashScope 接口的尺寸参数格式一致
        Integer width = optionsParam.getWidth();
        Integer height = optionsParam.getHeight();
        this.size = (width != null && height != null) ? width + "*" + height : null;
        Map<String, String> options = optionsParam.getOptions() == null ? Map.of() : optionsParam.getOptions();
        this.promptExtend = Boolean.parseBoolean(options.getOrDefault("promptExtend", "false"));
        this.negativePrompt = options.getOrDefault("negativePrompt", "");
        // 与旧实现保持一致：恒为图文交错输出
        this.enableInterleave = Boolean.TRUE;
    }

    @Override
    public Response<Image> generate(String prompt) {
        ImageGenerationMessage message = ImageGenerationMessage.builder()
                .role("user")
                .content(List.of(Map.of("text", prompt)))
                .build();
        ImageGenerationParam param = ImageGenerationParam.builder()
                .apiKey(apiKey)
                .model(model)
                .message(message)
                .size(size)
                .n(1)
                .promptExtend(promptExtend)
                .negativePrompt(negativePrompt)
                .enableInterleave(enableInterleave)
                .build();
        ImageGenerationResult result;
        try {
            result = client.call(param);
            // 任务型（异步）模型：提交成功后经 taskId 轮询取回最终结果
            if (result.getOutput() != null && StrUtil.isNotBlank(result.getOutput().getTaskId())
                    && (result.getOutput().getChoices() == null || result.getOutput().getChoices().isEmpty())) {
                result = client.wait(result.getOutput().getTaskId(), apiKey);
            }
        } catch (NoApiKeyException e) {
            throw new IllegalStateException("DashScope ApiKey 无效: " + e.getMessage(), e);
        } catch (UploadFileException e) {
            throw new IllegalStateException("DashScope 图片生成请求失败: " + e.getMessage(), e);
        }
        String imageUrl = this.extractImageUrl(result);
        if (StrUtil.isBlank(imageUrl)) {
            String detail = result.getMessage() != null ? result.getMessage() : String.valueOf(result.getOutput());
            throw new IllegalStateException("DashScope 图片生成未返回结果: " + detail);
        }
        return Response.from(Image.builder().url(URI.create(imageUrl)).build());
    }

    /**
     * 从结果中提取首张图片地址（choice.message.content 中的 image 项）
     *
     * @param result 图片生成结果
     * @return 图片地址；未找到时为 null
     */
    private String extractImageUrl(ImageGenerationResult result) {
        if (result.getOutput() == null || result.getOutput().getChoices() == null) {
            return null;
        }
        for (ImageGenerationOutput.Choice choice : result.getOutput().getChoices()) {
            if (choice.getMessage() == null || choice.getMessage().getContent() == null) {
                continue;
            }
            for (Map<String, Object> item : choice.getMessage().getContent()) {
                Object image = item.get("image");
                if (image != null && StrUtil.isNotBlank(image.toString())) {
                    return image.toString();
                }
            }
        }
        return null;
    }

}
