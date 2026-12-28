package com.lucky.ai.eval;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import com.lucky.ai.config.ConditionalOnAiEnabled;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
/**
 * 评测任务登记表
 * <p>
 * 评测在线程池里跑，取消不能靠中断线程——中断可能停在 HTTP 读、断在半条用例，
 * 结果是「取消了但统计和明细对不上」。这里用协作式取消：只置一个标志，
 * 执行线程读完当前用例后自行退出，已完成用例的明细与统计都保留。
 * <p>
 * 同时这张表也是「本进程有没有在跑这个批次」的唯一判据：
 * 表里没有记录却状态为 running，说明是上次进程遗留（或任务根本没提交成功），
 * 可以直接回收，不必等它自己超时。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Component
public class EvalTaskRegistry {

    private final Map<Long, AtomicBoolean> tasks = new ConcurrentHashMap<>();

    /**
     * 登记一个即将执行的批次
     * <p>
     * 同一批次重复登记时不覆盖既有取消标志：否则排队期间收到的取消信号会被新标志抹掉，
     * 用户以为已取消、执行线程却继续跑完整批。
     *
     * @param runId 批次ID
     */
    public void register(Long runId) {
        AtomicBoolean existing = tasks.putIfAbsent(runId, new AtomicBoolean(false));
        if (existing != null) {
            log.warn("评测批次已登记，保留既有取消标志 runId={} cancelled={}", runId, existing.get());
        }
    }

    /**
     * 请求取消
     *
     * @param runId 批次ID
     * @return true 表示命中本进程正在执行的任务，由执行线程负责落库；false 表示没有活任务
     */
    public boolean cancel(Long runId) {
        AtomicBoolean flag = tasks.get(runId);
        if (flag == null) {
            return false;
        }
        flag.set(true);
        log.info("评测批次收到取消信号 runId={}", runId);
        return true;
    }

    /**
     * 是否已被请求取消
     *
     * @param runId 批次ID
     */
    public boolean isCancelled(Long runId) {
        AtomicBoolean flag = tasks.get(runId);
        return flag != null && flag.get();
    }

    /**
     * 本进程是否正在执行该批次
     *
     * @param runId 批次ID
     */
    public boolean isActive(Long runId) {
        return tasks.containsKey(runId);
    }

    /**
     * 执行结束（含异常）后移除登记，避免线程池复用导致状态串号
     *
     * @param runId 批次ID
     */
    public void unregister(Long runId) {
        tasks.remove(runId);
    }

}
