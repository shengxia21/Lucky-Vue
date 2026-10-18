package com.lucky.common.ai.provider.image;

import com.lucky.common.ai.param.ImageOptionsParam;
import dev.langchain4j.model.image.ImageModel;

/**
 * 图片提供商接口（策略）
 *
 * @author lucky
 */
public interface ImageProvider {

    /**
     * 构建图片模型
     *
     * @param baseUrl      基础URL
     * @param apiKey       API密钥
     * @param optionsParam 图片生成选项参数
     * @return 图片模型
     */
    ImageModel buildImageModel(String baseUrl, String apiKey, ImageOptionsParam optionsParam);

    /**
     * 获取提供商名称
     *
     * @return 提供商名称
     */
    String getProviderName();

}
