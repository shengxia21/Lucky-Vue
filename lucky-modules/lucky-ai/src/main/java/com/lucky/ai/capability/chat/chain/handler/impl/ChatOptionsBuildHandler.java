package com.lucky.ai.capability.chat.chain.handler.impl;

import com.lucky.ai.capability.chat.chain.context.ChatStreamContext;
import com.lucky.ai.capability.chat.chain.handler.ChatStreamHandler;
import com.lucky.common.ai.param.ChatOptionsParam;
import com.lucky.common.core.enums.YesNo;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 聊天选项参数构建处理器（责任链末端）
 *
 * @author lucky
 */
@Component
@Order(200)
public class ChatOptionsBuildHandler implements ChatStreamHandler {

    @Override
    public String getName() {
        return "聊天选项参数构建处理器";
    }

    @Override
    public void handle(ChatStreamContext context) {
        // 装配构建 ChatOptions 所需参数：模型标志由模型校验处理器写入，思考 / 联网搜索开关取自原始请求参数
        ChatOptionsParam chatOptionsParam = ChatOptionsParam.builder()
                .model(context.getModel().getModel())
                .enableThinking(context.getRequest().getEnableThinking())
                .enableSearch(context.getRequest().getEnableSearch())
                .enableMultimodal(YesNo.YES.getCode().equals(context.getModel().getEnableMultimodal()))
                .build();
        context.setChatOptionsParam(chatOptionsParam);
    }

}
