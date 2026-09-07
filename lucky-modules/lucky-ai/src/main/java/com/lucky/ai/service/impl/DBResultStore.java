package com.lucky.ai.service.impl;

import com.lucky.ai.domain.AiImage;
import com.lucky.ai.enums.GenerateStatus;
import com.lucky.ai.mapper.AiImageMapper;
import com.lucky.common.ai.llm.image.service.ResultStore;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 数据库结果存储器
 *
 * @author lucky
 */
@Component
public class DBResultStore implements ResultStore {

    @Resource
    private AiImageMapper imageMapper;

    @Override
    public void onSuccess(Long id, String filePath) {
        AiImage image = new AiImage();
        image.setId(id);
        image.setGenerateStatus(GenerateStatus.SUCCESS.getCode());
        image.setPicUrl(filePath);
        image.setFinishTime(LocalDateTime.now());
        imageMapper.updateById(image);
    }

    @Override
    public void onFailure(Long id, String errorMessage) {
        AiImage image = new AiImage();
        image.setId(id);
        image.setGenerateStatus(GenerateStatus.FAIL.getCode());
        image.setErrorMessage(errorMessage);
        imageMapper.updateById(image);
    }

}
