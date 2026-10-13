package com.lucky.ai.capability.image;

import cn.hutool.core.bean.BeanUtil;
import com.lucky.ai.domain.AiApiKey;
import com.lucky.ai.domain.AiImage;
import com.lucky.ai.domain.AiModel;
import com.lucky.ai.enums.GenerateStatus;
import com.lucky.ai.mapper.AiImageMapper;
import com.lucky.ai.service.IAiApiKeyService;
import com.lucky.ai.service.IAiModelService;
import com.lucky.common.core.enums.YesNo;
import com.lucky.common.security.utils.SecurityUtils;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

/**
 * 图片生成服务类
 *
 * @author lucky
 */
@Service
public class ImageGenerateService {

    @Resource
    private AiImageMapper imageMapper;

    @Resource
    private IAiModelService modelService;
    @Resource
    private IAiApiKeyService apiKeyService;

    @Resource
    private ImageGenerateExecutor imageGenerateExecutor;

    /**
     * 执行图片生成
     *
     * @param request 图片请求
     * @return 结果
     */
    public boolean executeImageGeneration(ImageRequest request) {
        // 校验模型是否有效
        AiModel model = modelService.validateModel(request.getModelId());
        // 校验apiKey是否有效
        AiApiKey apiKey = apiKeyService.validateApiKey(model.getKeyId());

        // 保存数据库
        AiImage image = BeanUtil.toBean(request, AiImage.class);
        image.setUserId(SecurityUtils.getUserId());
        image.setProvider(model.getProvider());
        image.setModel(model.getModel());
        image.setIsPublic(YesNo.NO.getCode());
        image.setGenerateStatus(GenerateStatus.IN_PROGRESS.getCode());
        imageMapper.insert(image);

        // 调用图片生成服务：生成参数取自落库后的图片记录，密钥信息一并传递
        imageGenerateExecutor.generateImage(image, apiKey);
        return true;
    }

}
