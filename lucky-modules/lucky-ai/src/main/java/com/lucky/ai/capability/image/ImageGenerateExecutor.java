package com.lucky.ai.capability.image;

import cn.hutool.core.codec.Base64;
import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpUtil;
import com.lucky.ai.domain.AiApiKey;
import com.lucky.ai.domain.AiImage;
import com.lucky.ai.enums.GenerateStatus;
import com.lucky.ai.mapper.AiImageMapper;
import com.lucky.common.ai.factory.ImageProviderFactory;
import com.lucky.common.ai.param.ImageOptionsParam;
import com.lucky.common.ai.provider.image.ImageProvider;
import com.lucky.common.core.config.LuckyConfig;
import com.lucky.common.core.exception.file.FileUploadException;
import com.lucky.common.core.utils.file.FileUtils;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.image.ImageModel;
import org.springframework.ai.image.ImageOptions;
import org.springframework.ai.image.ImagePrompt;
import org.springframework.ai.image.ImageResponse;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 图片生成执行器
 *
 * @author lucky
 */
@Slf4j
@Component
public class ImageGenerateExecutor {

    @Resource
    private ImageProviderFactory imageFactory;

    @Resource
    private AiImageMapper imageMapper;

    /**
     * 异步生成图片：调用模型 → 上传文件 → 回填终态
     *
     * @param image  图片记录（提示词、尺寸、绘制参数、模型与提供商均取自该记录）
     * @param apiKey 模型密钥（提供 API 地址与密钥）
     */
    @Async
    public void generateImage(AiImage image, AiApiKey apiKey) {
        try {
            // 获取图片提供商策略
            ImageProvider provider = imageFactory.getOriginalProvider(image.getProvider());
            // 构建请求选项
            ImageOptions imageOptions = provider.buildImageOptions(ImageOptionsParam.builder()
                    .model(image.getModel())
                    .width(image.getWidth())
                    .height(image.getHeight())
                    .options(this.toDrawOptions(image.getOptions()))
                    .build());
            // 构建 ImageModel
            ImageModel imageModel = provider.buildImageModel(apiKey.getUrl(), apiKey.getApiKey());
            // 构建 Prompt
            ImagePrompt prompt = new ImagePrompt(image.getPrompt(), imageOptions);
            // 执行请求
            ImageResponse response = imageModel.call(prompt);

            // 上传到文件服务
            String filePath = this.uploadImage(response);
            // 回填成功结果
            this.markSuccess(image.getId(), filePath);
        } catch (Exception ex) {
            log.error("执行异步绘制图片失败, imageId={}, model={}, error={}", image.getId(), image.getModel(), ex.getMessage());
            // 回填失败结果
            this.markFailure(image.getId(), ex.getMessage());
        }
    }

    /**
     * 上传图片到文件服务
     *
     * @param response 图片响应
     * @return 图片路径
     * @throws FileUploadException 上传失败
     */
    private String uploadImage(ImageResponse response) throws FileUploadException {
        try {
            String b64Json = response.getResult().getOutput().getB64Json();
            String url = response.getResult().getOutput().getUrl();
            byte[] fileContent = StrUtil.isNotEmpty(b64Json) ? Base64.decode(b64Json) : HttpUtil.downloadBytes(url);
            return FileUtils.writeBytes(fileContent, LuckyConfig.getGenerateImagePath());
        } catch (IOException e) {
            throw new FileUploadException("上传图片到文件服务失败");
        }
    }

    /**
     * 回填生成成功终态（图片地址与完成时间）
     *
     * @param id       图片编号
     * @param filePath 图片路径
     */
    private void markSuccess(Long id, String filePath) {
        AiImage image = new AiImage();
        image.setId(id);
        image.setGenerateStatus(GenerateStatus.SUCCESS.getCode());
        image.setPicUrl(filePath);
        image.setFinishTime(LocalDateTime.now());
        imageMapper.updateById(image);
    }

    /**
     * 回填生成失败终态（失败原因）
     *
     * @param id           图片编号
     * @param errorMessage 错误信息
     */
    private void markFailure(Long id, String errorMessage) {
        AiImage image = new AiImage();
        image.setId(id);
        image.setGenerateStatus(GenerateStatus.FAIL.getCode());
        image.setErrorMessage(errorMessage);
        imageMapper.updateById(image);
    }

    /**
     * 绘制参数转字符串绘制参数（各提供商的扩展参数均按字符串读取）
     *
     * @param options 绘制参数（图片记录中为 JSON 反序列化后的对象）
     * @return 字符串绘制参数；无绘制参数时为空 Map
     */
    private Map<String, String> toDrawOptions(Map<String, Object> options) {
        if (options == null || options.isEmpty()) {
            return Map.of();
        }
        Map<String, String> drawOptions = new HashMap<>(options.size());
        options.forEach((name, value) -> drawOptions.put(name, value == null ? "" : value.toString()));
        return drawOptions;
    }

}
