package com.lucky.common.ai.provider.image;

import com.lucky.common.ai.param.ImageOptionsParam;
import org.springframework.ai.image.ImageModel;
import org.springframework.ai.image.ImageOptions;

/**
 * 图片提供商接口（策略）
 *
 * @author lucky
 */
public interface ImageProvider {

    /**
     * 构建图片模型
     *
     * @param baseUrl 基础URL
     * @param apiKey  API密钥
     * @return 图片模型
     */
    ImageModel buildImageModel(String baseUrl, String apiKey);

    /**
     * 构建图片选项
     *
     * @param imageOptionsParam 图片生成选项参数
     * @return 图片生成选项
     */
    ImageOptions buildImageOptions(ImageOptionsParam imageOptionsParam);

    /**
     * 获取提供商名称
     *
     * @return 提供商名称
     */
    String getProviderName();

}
