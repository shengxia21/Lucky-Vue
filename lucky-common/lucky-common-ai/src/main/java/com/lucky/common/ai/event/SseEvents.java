package com.lucky.common.ai.event;

/**
 * SSE 事件名
 * <p>
 * 对话、RAG、智能体三处推流共用这套事件名，前端 {@code api/ai} 下的流式接口按名字分发。
 * 改名必须两侧同步，否则前端会把未知事件统统当作 message 处理，表现为内容重复或丢失。
 * <p>
 * 放在内核是为了让事件名随能力一起发布：任何接入方都能复用同一套契约，
 * 不用再各自维护一份字符串常量。
 *
 * @author lucky
 */
public final class SseEvents {

    /**
     * 开始，携带 traceId 等本次调用的元信息
     */
    public static final String START = "start";

    /**
     * 工具调用过程，payload.type 取值见 {@link ToolEventTypes}
     */
    public static final String TOOL = "tool";

    /**
     * 增量内容
     */
    public static final String MESSAGE = "message";

    /**
     * 检索命中的引用片段，仅 RAG 场景使用
     */
    public static final String REFERENCES = "references";

    /**
     * 正常结束，携带 traceId 与耗时
     */
    public static final String DONE = "done";

    /**
     * 异常结束，携带提示文案
     */
    public static final String ERROR = "error";

    private SseEvents() {
    }

}
