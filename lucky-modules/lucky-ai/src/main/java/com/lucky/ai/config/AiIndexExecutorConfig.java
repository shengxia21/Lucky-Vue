package com.lucky.ai.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 文档索引线程池
 * <p>
 * 索引是「用户不盯着看」的后台任务：解析 PDF、切分、批量向量化，一份文档几十秒很正常。
 * 它此前和智能体对话共用一个池，用户上传完文档马上提问，就会排在索引任务后面——
 * 表现是对话迟迟不出字，但日志里一切正常。
 * <p>
 * 参数取舍：
 * <ul>
 *     <li>核心 1：索引是重活，串行处理最稳，也避免批量向量化把模型额度瞬间打满；</li>
 *     <li>最大 2：偶发两台并发上传时能并行，不会长时间堆积；</li>
 *     <li>队列 50：队列本身就是「待解析清单」，允许积压；</li>
 *     <li>拒绝策略抛异常：真堆满时让调用方把文档标成失败并提示重试，而不是留一条永远「待解析」的记录。</li>
 * </ul>
 *
 * @author lucky
 */
@ConditionalOnAiEnabled
@Configuration
public class AiIndexExecutorConfig {

    /**
     * 索引执行器的 Bean 名称，{@code @Async} 按名称引用
     */
    public static final String EXECUTOR_BEAN = "aiIndexExecutor";

    private static final int CORE_POOL_SIZE = 1;

    private static final int MAX_POOL_SIZE = 2;

    private static final int QUEUE_CAPACITY = 50;

    private static final int KEEP_ALIVE_SECONDS = 60;

    private static final int AWAIT_TERMINATION_SECONDS = 30;

    @Bean(name = EXECUTOR_BEAN)
    public ThreadPoolTaskExecutor aiIndexExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(CORE_POOL_SIZE);
        executor.setMaxPoolSize(MAX_POOL_SIZE);
        executor.setQueueCapacity(QUEUE_CAPACITY);
        executor.setKeepAliveSeconds(KEEP_ALIVE_SECONDS);
        executor.setThreadNamePrefix("ai-index-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(AWAIT_TERMINATION_SECONDS);
        return executor;
    }

}
