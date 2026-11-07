package com.lucky.common.ai.spi;

import com.lucky.common.ai.model.AiUsage;

/**
 * 调用用量接收端
 * <p>
 * 内核只负责产生用量数据，落库、计费、告警等由业务层实现。
 *
 * @author lucky
 */
@FunctionalInterface
public interface AiUsageSink {

    /**
     * 接收一次调用的用量
     *
     * @param usage 用量数据
     */
    void accept(AiUsage usage);

}
