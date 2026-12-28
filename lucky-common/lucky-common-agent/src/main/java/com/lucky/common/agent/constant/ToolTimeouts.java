package com.lucky.common.agent.constant;

/**
 * 工具调用超时
 * <p>
 * 工具是外部依赖，必须设上限，否则上游接口挂起会拖死整个对话线程——
 * SSE 连接一直不返回，用户看到的就是「一直在思考」。
 * <p>
 * 读超时取 30 秒：多数内部接口在 1 秒内返回，30 秒足够覆盖慢查询，
 * 又不会让用户等太久。如需更长的批量任务，应改为异步任务而非同步工具。
 *
 * @author lucky
 */
public final class ToolTimeouts {

    /**
     * 建立连接超时（毫秒）
     */
    public static final int CONNECT_TIMEOUT_MS = 5000;

    /**
     * 响应读取超时（毫秒）
     */
    public static final int READ_TIMEOUT_MS = 30000;

    private ToolTimeouts() {
    }

}
