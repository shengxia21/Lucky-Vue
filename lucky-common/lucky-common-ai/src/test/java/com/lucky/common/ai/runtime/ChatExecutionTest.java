package com.lucky.common.ai.runtime;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * 对话执行句柄
 * <p>
 * 断连取消的约束有三个：外部取消要能中断执行线程、线程内部发现断连时不能自我中断、
 * 任务结束后取消必须失效——最后一条一旦出错，线程池里接手的下一个对话会被莫名打断。
 *
 * @author lucky
 */
class ChatExecutionTest {

    @Test
    @DisplayName("外部取消：中断正在执行的工作线程")
    void cancelInterruptsBoundWorker() throws Exception {
        ChatExecution execution = new ChatExecution();
        CountDownLatch bound = new CountDownLatch(1);
        AtomicBoolean interrupted = new AtomicBoolean(false);

        Thread worker = new Thread(() -> {
            execution.bind(Thread.currentThread());
            bound.countDown();
            try {
                Thread.sleep(TimeUnit.SECONDS.toMillis(5));
            } catch (InterruptedException e) {
                interrupted.set(true);
            }
        }, "chat-worker");
        worker.start();
        assertThat(bound.await(1, TimeUnit.SECONDS)).isTrue();

        assertThat(execution.cancel()).isTrue();
        worker.join(TimeUnit.SECONDS.toMillis(2));

        assertThat(interrupted).isTrue();
        assertThat(execution.isCancelled()).isTrue();
    }

    @Test
    @DisplayName("执行线程内部取消（推送失败）：只置标志，不自我中断")
    void cancelInsideWorkerDoesNotInterruptSelf() {
        ChatExecution execution = new ChatExecution();
        execution.bind(Thread.currentThread());

        assertThat(execution.cancel()).isTrue();

        assertThat(execution.isCancelled()).isTrue();
        assertThat(Thread.currentThread().isInterrupted()).isFalse();
    }

    @Test
    @DisplayName("任务还没开始就取消：只置标志，任务启动后自行退出")
    void cancelBeforeBindOnlySetsFlag() {
        ChatExecution execution = new ChatExecution();

        assertThat(execution.cancel()).isTrue();

        assertThat(execution.isCancelled()).isTrue();
        assertThat(Thread.currentThread().isInterrupted()).isFalse();
    }

    @Test
    @DisplayName("任务结束后取消无效，不会误伤线程池里的下一个任务")
    void cancelAfterFinishIsIgnored() {
        ChatExecution execution = new ChatExecution();
        execution.bind(Thread.currentThread());
        execution.finish();

        assertThat(execution.cancel()).isFalse();
        assertThat(execution.isCancelled()).isFalse();
    }

    @Test
    @DisplayName("重复取消幂等，不抛异常")
    void cancelIsIdempotent() {
        ChatExecution execution = new ChatExecution();
        execution.bind(Thread.currentThread());

        assertThat(execution.cancel()).isTrue();
        assertThatCode(execution::cancel).doesNotThrowAnyException();
        assertThat(execution.isCancelled()).isTrue();
    }

    @Test
    @DisplayName("取消时执行注册的回调；注册在取消之后也立即执行")
    void runsCancelHooksOnce() {
        ChatExecution execution = new ChatExecution();
        AtomicInteger first = new AtomicInteger();
        AtomicInteger second = new AtomicInteger();

        execution.onCancel(first::incrementAndGet);
        execution.onCancel(second::incrementAndGet);
        execution.cancel();
        execution.cancel();
        execution.onCancel(first::incrementAndGet);

        assertThat(first).hasValue(2);
        assertThat(second).hasValue(1);
    }

    @Test
    @DisplayName("任务结束后清空取消回调，不再触发")
    void clearsCancelHooksAfterFinish() {
        ChatExecution execution = new ChatExecution();
        AtomicBoolean ran = new AtomicBoolean(false);
        execution.onCancel(() -> ran.set(true));
        execution.finish();

        assertThat(execution.cancel()).isFalse();
        assertThat(ran).isFalse();
    }

}
