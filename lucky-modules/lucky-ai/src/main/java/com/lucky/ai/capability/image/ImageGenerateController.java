package com.lucky.ai.capability.image;

import com.lucky.common.core.domain.R;
import com.lucky.common.mybatis.core.controller.BaseController;
import jakarta.annotation.Resource;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 图片生成控制器
 *
 * @author lucky
 */
@RestController
@RequestMapping("/ai/image")
public class ImageGenerateController extends BaseController {

    @Resource
    private ImageGenerateService imageGenerateService;

    /**
     * 图片生成
     */
    @PostMapping("/generate")
    public R<Void> imageGeneration(@Validated @RequestBody ImageRequest request) {
        return toAjax(imageGenerateService.executeImageGeneration(request));
    }

}
