package com.lucky.ai.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 智能体对话线程池
 * <p>
 * 对话是「用户在前台等结果」的任务，必须与后台批处理（文档索引、评测）分开：
 * 共用默认池时，一批索引任务就能把线程占满，对话请求只能在队列里干等，且没有任何报错。
 * <p>
 * 参数取舍：
 * <ul>
 *     <li>核心 = 最大 = 8：与 Spring Boot 默认值对齐，上线不改变现有并发表现；</li>
 *     <li>队列 16：允许短时突发排队，一次对话按 30 秒估，最后一位最多等 1 分钟；</li>
 *     <li>拒绝策略抛异常：队列满时不能让用户继续对着「思考中」等下去，
 *         由业务侧翻译成「当前使用人数较多，请稍后重试」并结束 SSE 连接；</li>
 *     <li>关闭时等 15 秒：让进行中的对话有机会收尾，超时则放弃。</li>
 * </ul>
 * 线程名统一前缀 {@code ai-chat-}，与 {@code ai-index-}、{@code ai-eval-} 区分。
 *
 * @author lucky
 */
@ConditionalOnAiEnabled
@Configuration
public class AiChatExecutorConfig {

    /**
     * 对话执行器的 Bean 名称，注入方统一引用该常量
     */
    public static final String EXECUTOR_BEAN = "aiChatExecutor";

    private static final int CORE_POOL_SIZE = 8;

    private static final int MAX_POOL_SIZE = 8;

    private static final int QUEUE_CAPACITY = 16;

    private static final int KEEP_ALIVE_SECONDS = 60;

    private static final int AWAIT_TERMINATION_SECONDS = 15;

    @Bean(name = EXECUTOR_BEAN)
    public ThreadPoolTaskExecutor aiChatExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(CORE_POOL_SIZE);
        executor.setMaxPoolSize(MAX_POOL_SIZE);
        executor.setQueueCapacity(QUEUE_CAPACITY);
        executor.setKeepAliveSeconds(KEEP_ALIVE_SECONDS);
        executor.setThreadNamePrefix("ai-chat-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(AWAIT_TERMINATION_SECONDS);
        return executor;
    }

}
