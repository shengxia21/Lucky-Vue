package com.lucky.common.ai.spi;

/**
 * 线程上下文传播器
 * <p>
 * 模型回调、工具调用与后续轮次可能发生在框架自己的线程上，而业务侧的
 * 用户快照、工具事件上下文、评测标记都是 ThreadLocal，直接在回调线程读取只会拿到空值。
 * <p>
 * 业务实现本接口后，内核的流式模型会在发起调用时 {@link #capture()} 一份快照，
 * 在每个回调执行前 {@link #apply(Object)} 恢复，执行后还原，
 * 避免线程池复用导致上下文串号。
 *
 * @author lucky
 */
public interface AiCallContextPropagator {

    /**
     * 在当前线程抓取上下文快照
     *
     * @return 快照对象，可为 null
     */
    Object capture();

    /**
     * 在回调线程恢复快照
     *
     * @param snapshot {@link #capture()} 的返回值，可能为 null
     */
    void apply(Object snapshot);

    /**
     * 清空当前线程上的上下文
     */
    void clear();

}
