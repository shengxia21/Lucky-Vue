package com.lucky.common.ai.param;

import lombok.Builder;
import lombok.Data;

import java.util.Map;

/**
 * 图片选项参数
 *
 * @author lucky
 */
@Data
@Builder
public class ImageOptionsParam {

    /**
     * 模型标志
     */
    private String model;

    /**
     * 图片宽度
     */
    private Integer width;

    /**
     * 图片高度
     */
    private Integer height;

    /**
     * 绘制参数，不同 provider 的不同参数
     */
    private Map<String, String> options;

}
