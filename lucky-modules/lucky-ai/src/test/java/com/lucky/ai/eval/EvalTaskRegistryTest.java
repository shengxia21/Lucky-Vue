package com.lucky.ai.eval;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 评测任务登记表
 * <p>
 * 这张表同时承担两个职责：协作式取消的标志位，以及「本进程是否真的在跑」的判据。
 * 后者一旦出错，残留批次就无法被回收，数据集会被永久锁死。
 *
 * @author lucky
 */
class EvalTaskRegistryTest {

    private final EvalTaskRegistry registry = new EvalTaskRegistry();

    @Test
    @DisplayName("登记后可判定为运行中，取消后标志生效")
    void registerAndCancel() {
        registry.register(1L);

        assertThat(registry.isActive(1L)).isTrue();
        assertThat(registry.isCancelled(1L)).isFalse();

        assertThat(registry.cancel(1L)).isTrue();
        assertThat(registry.isCancelled(1L)).isTrue();
    }

    @Test
    @DisplayName("没有在跑的任务时取消返回 false，调用方可据此直接收尾")
    void cancelWithoutTask() {
        assertThat(registry.cancel(2L)).isFalse();
        assertThat(registry.isCancelled(2L)).isFalse();
        assertThat(registry.isActive(2L)).isFalse();
    }

    @Test
    @DisplayName("重复登记不覆盖已置位的取消标志")
    void reRegisterKeepsPendingCancel() {
        registry.register(4L);
        registry.cancel(4L);

        registry.register(4L);

        assertThat(registry.isActive(4L)).isTrue();
        assertThat(registry.isCancelled(4L)).isTrue();
    }

    @Test
    @DisplayName("摘牌后不再视为运行中，取消标志随之丢弃")
    void unregisterClearsState() {
        registry.register(3L);
        registry.cancel(3L);
        registry.unregister(3L);

        assertThat(registry.isActive(3L)).isFalse();
        assertThat(registry.isCancelled(3L)).isFalse();
    }

}
