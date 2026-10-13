package com.lucky.common.ai.param;

import lombok.Builder;
import lombok.Data;

/**
 * 聊天选项参数
 *
 * @author lucky
 */
@Data
@Builder
public class ChatOptionsParam {

    /**
     * 模型标志
     */
    private String model;

    /**
     * 是否开启深度思考
     */
    private Boolean enableThinking;

    /**
     * 是否开启联网搜索
     */
    private Boolean enableSearch;

}
