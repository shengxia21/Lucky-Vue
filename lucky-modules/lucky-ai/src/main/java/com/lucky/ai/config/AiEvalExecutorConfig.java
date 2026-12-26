package com.lucky.ai.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 评测专用线程池
 * <p>
 * 评测是分钟级的批量任务，一批几十条用例会长时间占住线程。如果和智能体对话共用
 * Spring Boot 默认的 {@code applicationTaskExecutor}，跑批期间的对话请求就得排队，
 * 表现出来就是「点了没反应」，但日志里没有任何报错——这类资源争抢最难排查。
 * <p>
 * 容量按「评测自身的并发需求」定：
 * <ul>
 *     <li>核心 2：允许两个数据集同时跑，再多也只是排队，不会争抢到彼此超时；</li>
 *     <li>队列 20：排队上限，满了直接拒绝。静默堆积几百个批次比拒绝更难处理；</li>
 *     <li>拒绝策略抛异常：触发接口会把它翻译成可读提示，并把批次置为失败，不留 running；</li>
 *     <li>关闭时等待 30 秒：让正在跑的批次有机会把统计落库，超出则放弃。</li>
 * </ul>
 * 线程名统一前缀 {@code ai-eval-}，跑批时用 jstack 或监控能一眼认出来。
 *
 * @author lucky
 */
@ConditionalOnAiEnabled
@Configuration
public class AiEvalExecutorConfig {

    /**
     * 评测执行器的 Bean 名称，注入方统一引用该常量
     */
    public static final String EXECUTOR_BEAN = "aiEvalExecutor";

    private static final int CORE_POOL_SIZE = 2;

    private static final int MAX_POOL_SIZE = 2;

    private static final int QUEUE_CAPACITY = 20;

    private static final int KEEP_ALIVE_SECONDS = 60;

    private static final int AWAIT_TERMINATION_SECONDS = 30;

    @Bean(name = EXECUTOR_BEAN)
    public ThreadPoolTaskExecutor aiEvalExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(CORE_POOL_SIZE);
        executor.setMaxPoolSize(MAX_POOL_SIZE);
        executor.setQueueCapacity(QUEUE_CAPACITY);
        executor.setKeepAliveSeconds(KEEP_ALIVE_SECONDS);
        executor.setThreadNamePrefix("ai-eval-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(AWAIT_TERMINATION_SECONDS);
        // 不在这里调 initialize()：@Bean 返回的对象由容器触发 afterPropertiesSet，重复初始化会多建一个池
        return executor;
    }

}
