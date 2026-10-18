package com.lucky.common.ai.provider.image.impl;

import cn.hutool.core.util.StrUtil;
import com.lucky.common.ai.enums.Provider;
import com.lucky.common.ai.param.ImageOptionsParam;
import com.lucky.common.ai.provider.image.ImageProvider;
import com.lucky.common.ai.provider.image.adapter.DashScopeImageGenerationModel;
import dev.langchain4j.community.model.dashscope.WanxImageModel;
import dev.langchain4j.model.image.ImageModel;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 通义万相图片策略
 *
 * @author lucky
 */
@Component
public class TongYiImageProviderImpl implements ImageProvider {

    /**
     * 新一代图片生成模型前缀（qwen-image 与 wan2.x 系列走 image-generation 接口，经典 wanx 系列走 ImageSynthesis）
     */
    private static final String QWEN_IMAGE_PREFIX = "qwen-image";

    private static final String WAN_NEW_PREFIX = "wan2.";

    @Override
    public ImageModel buildImageModel(String baseUrl, String apiKey, ImageOptionsParam optionsParam) {
        String model = optionsParam.getModel();
        // 新一代模型（qwen-image / wan2.x，对应 SDK ImageGeneration$Models 常量集）
        // LangChain4j 社区版未封装，走自研适配（image-generation 接口）
        if (StrUtil.startWithIgnoreCase(model, QWEN_IMAGE_PREFIX) || StrUtil.startWithIgnoreCase(model, WAN_NEW_PREFIX)) {
            return new DashScopeImageGenerationModel(baseUrl, apiKey, optionsParam);
        }
        // 经典万相（wanx）系列：走 LangChain4j 社区版 ImageSynthesis 封装
        // baseUrl 空白时 SDK 自动回退默认基址
        WanxImageModel.WanxImageModelBuilder builder = WanxImageModel.builder()
                .apiKey(apiKey)
                .modelName(optionsParam.getModel())
                .baseUrl(baseUrl);
        Map<String, String> options = optionsParam.getOptions() == null ? Map.of() : optionsParam.getOptions();
        // 负向提示词（空串视为未配置）
        String negativePrompt = options.getOrDefault("negativePrompt", "");
        if (StrUtil.isNotBlank(negativePrompt)) {
            builder.negativePrompt(negativePrompt);
        }
        // 提示词扩展
        builder.promptExtend(Boolean.parseBoolean(options.getOrDefault("promptExtend", "false")));
        WanxImageModel imageModel = builder.build();
        // 宽高 → size（width*height）：SDK 尺寸枚举仅覆盖固定档位，任意尺寸经参数定制器下发
        Integer width = optionsParam.getWidth();
        Integer height = optionsParam.getHeight();
        if (width != null && height != null) {
            String size = width + "*" + height;
            imageModel.setImageSynthesisParamCustomizer(param -> {
                param.size(size);
                param.n(1);
            });
        }
        return imageModel;
    }

    @Override
    public String getProviderName() {
        return Provider.TONG_YI.getCode();
    }

}
