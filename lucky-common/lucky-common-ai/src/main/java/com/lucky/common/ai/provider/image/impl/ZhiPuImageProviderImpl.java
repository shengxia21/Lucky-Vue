package com.lucky.common.ai.provider.image.impl;

import com.lucky.common.ai.enums.Provider;
import com.lucky.common.ai.param.ImageOptionsParam;
import com.lucky.common.ai.provider.image.ImageProvider;
import org.springframework.ai.image.ImageModel;
import org.springframework.ai.image.ImageOptions;
import org.springframework.ai.zhipuai.ZhiPuAiImageModel;
import org.springframework.ai.zhipuai.ZhiPuAiImageOptions;
import org.springframework.ai.zhipuai.api.ZhiPuAiImageApi;
import org.springframework.stereotype.Component;

/**
 * 智普策略
 *
 * @author lucky
 */
@Component
public class ZhiPuImageProviderImpl implements ImageProvider {

    @Override
    public ImageModel buildImageModel(String baseUrl, String apiKey) {
        ZhiPuAiImageApi zhiPuAiImageApi = new ZhiPuAiImageApi(apiKey);
        return new ZhiPuAiImageModel(zhiPuAiImageApi);
    }

    @Override
    public ImageOptions buildImageOptions(ImageOptionsParam imageOptionsParam) {
        return ZhiPuAiImageOptions.builder()
                .model(imageOptionsParam.getModel())
                .build();
    }

    @Override
    public String getProviderName() {
        return Provider.ZHI_PU.getCode();
    }

}
