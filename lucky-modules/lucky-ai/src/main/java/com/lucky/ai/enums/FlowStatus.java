package com.lucky.ai.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 流状态
 *
 * @author lucky
 */
@Getter
@RequiredArgsConstructor
public enum FlowStatus {

    /**
     * 生成中（助手占位消息的初始状态）
     */
    STREAMING("streaming"),

    /**
     * 已完成
     */
    COMPLETED("completed"),

    /**
     * 已失败（流式请求异常，含超时）
     */
    FAILED("failed"),

    /**
     * 已中断（客户端取消）
     */
    ABORTED("aborted");

    private final String value;

}
