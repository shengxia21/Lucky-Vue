package com.lucky.ai.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 线程池参数
 * <p>
 * 池子的参数就是行为契约：核心数决定「能让多少人同时在跑」，队列决定「多少人先排队」，
 * 拒绝策略决定「排不下时是静默等待还是明确告知」。这里把三者的组合钉住，
 * 避免以后调参时不小心把有界队列改成无界，又退回「点了没反应」。
 *
 * @author lucky
 */
class AiExecutorConfigTest {

    @Test
    @DisplayName("对话池：8 并发 + 16 排队，超出即拒绝，线程名可辨认")
    void chatExecutorContract() {
        ThreadPoolTaskExecutor executor = new AiChatExecutorConfig().aiChatExecutor();

        assertThat(executor.getCorePoolSize()).isEqualTo(8);
        assertThat(executor.getMaxPoolSize()).isEqualTo(8);
        assertThat(executor.getQueueCapacity()).isEqualTo(16);
        assertThat(executor.getThreadNamePrefix()).isEqualTo("ai-chat-");

        executor.initialize();
        try {
            assertThat(executor.getThreadPoolExecutor().getRejectedExecutionHandler())
                .isInstanceOf(ThreadPoolExecutor.AbortPolicy.class);
        } finally {
            executor.shutdown();
        }
    }

    @Test
    @DisplayName("索引池：串行为主、允许积压，与对话池互不共用")
    void indexExecutorContract() {
        ThreadPoolTaskExecutor executor = new AiIndexExecutorConfig().aiIndexExecutor();

        assertThat(executor.getCorePoolSize()).isEqualTo(1);
        assertThat(executor.getMaxPoolSize()).isEqualTo(2);
        assertThat(executor.getQueueCapacity()).isEqualTo(50);
        assertThat(executor.getThreadNamePrefix()).isEqualTo("ai-index-");

        executor.initialize();
        try {
            assertThat(executor.getThreadPoolExecutor().getRejectedExecutionHandler())
                .isInstanceOf(ThreadPoolExecutor.AbortPolicy.class);
        } finally {
            executor.shutdown();
        }
    }

    @Test
    @DisplayName("两个池的 Bean 名称必须不同，否则容器里会互相顶掉")
    void beanNamesAreDistinct() {
        assertThat(AiChatExecutorConfig.EXECUTOR_BEAN)
            .isNotEqualTo(AiIndexExecutorConfig.EXECUTOR_BEAN)
            .isNotEqualTo(AiEvalExecutorConfig.EXECUTOR_BEAN);
        assertThat(AiIndexExecutorConfig.EXECUTOR_BEAN)
            .isNotEqualTo(AiEvalExecutorConfig.EXECUTOR_BEAN);
    }

}
