package com.lucky.common.ai.runtime;

import lombok.extern.slf4j.Slf4j;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 一次对话的执行句柄
 * <p>
 * 用户在对话过程中关闭页面、切走或点「停止」，SSE 连接就断了。若不处理，
 * 服务端仍会把剩余步骤跑完：继续向模型要 token、继续调工具，既烧钱也占线程。
 * <p>
 * 这里用一个句柄连接「SSE 生命周期」和「执行线程」：
 * <ul>
 *     <li>SSE 超时或写失败时调用 {@link #cancel()}，置取消标志并中断执行线程；</li>
 *     <li>执行线程在开始前、每次推流前、每次工具调用前检查标志，尽早收手；</li>
 *     <li>任务结束必须调 {@link #finish()}，否则取消可能中断到线程池里复用的下一个任务。</li>
 * </ul>
 * 中断是「尽力而为」：模型正在网络读、工具正在等 HTTP 响应时，可能要等到下一次
 * 读返回才真正停下。真正省下的是后续轮次与工具调用，而不是已经发出的那次请求。
 * <p>
 * 取消时还会执行通过 {@link #onCancel(Runnable)} 注册的回调，用于释放模型包装层持有的
 * 调用守卫租约——即使上游模型迟迟不回调，配额预扣也不会一直挂到过期。
 *
 * @author lucky
 */
@Slf4j
public final class ChatExecution {

    /**
     * 执行该对话的线程，任务提交后由工作线程自行绑定
     */
    private final AtomicReference<Thread> worker = new AtomicReference<>();

    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    private final AtomicBoolean finished = new AtomicBoolean(false);

    /**
     * 取消回调，取消时执行一次后清空
     */
    private final List<Runnable> cancelHooks = new CopyOnWriteArrayList<>();

    /**
     * 绑定执行线程
     * <p>
     * 若取消先于绑定发生（任务还在队列里就断开了），只置标志、不中断；
     * 工作线程启动后自行检查 {@link #isCancelled()} 直接退出。
     *
     * @param thread 执行线程
     */
    public void bind(Thread thread) {
        if (thread != null && !finished.get()) {
            worker.set(thread);
        }
    }

    /**
     * 是否已被取消
     */
    public boolean isCancelled() {
        return cancelled.get();
    }

    /**
     * 请求取消
     *
     * @return true 已受理或此前已取消；false 任务已结束，无需处理
     */
    public boolean cancel() {
        if (finished.get()) {
            return false;
        }
        if (!cancelled.compareAndSet(false, true)) {
            return true;
        }
        Thread thread = worker.get();
        // 从执行线程内部调用（如推送时发现连接已断）时不能自我中断：
        // 置标志即可，中断自己的线程会把异常抛到正在跑的调用栈里，反而更乱
        if (thread != null && thread != Thread.currentThread()) {
            thread.interrupt();
        }
        runCancelHooks();
        return true;
    }

    /**
     * 注册取消回调：任务已取消时立即执行，任务结束时清空不再触发
     *
     * @param hook 取消回调，可为空
     */
    public void onCancel(Runnable hook) {
        if (hook == null) {
            return;
        }
        if (cancelled.get()) {
            runHook(hook);
            return;
        }
        cancelHooks.add(hook);
        // 注册期间恰好被取消：补执行一次，避免漏掉
        if (cancelled.get() && cancelHooks.remove(hook)) {
            runHook(hook);
        }
    }

    /**
     * 标记任务结束
     * <p>
     * 必须在 finally 中调用：解绑线程后，后续的取消请求不会再中断任何线程，
     * 避免误伤线程池里接手的下一个任务。
     */
    public void finish() {
        finished.set(true);
        worker.set(null);
        cancelHooks.clear();
    }

    private void runCancelHooks() {
        for (Runnable hook : cancelHooks) {
            if (cancelHooks.remove(hook)) {
                runHook(hook);
            }
        }
    }

    private void runHook(Runnable hook) {
        try {
            hook.run();
        } catch (Exception e) {
            log.warn("取消回调执行失败，不影响主流程", e);
        }
    }

}
