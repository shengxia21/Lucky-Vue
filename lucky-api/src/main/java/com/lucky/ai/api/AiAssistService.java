package com.lucky.ai.api;

import com.lucky.ai.api.domain.AiAssistCommand;
import com.lucky.ai.api.domain.AiAssistResult;
import com.lucky.ai.api.domain.AiAssistStreamListener;

/**
 * AI 助手服务
 * <p>
 * 面向业务模块的 AI 接入入口：业务只声明场景与消息，模型路由、降级、
 * 计量与配额校验全部由平台完成，调用方不需要持有任何模型客户端。
 * <p>
 * 引入方式：业务模块只依赖 {@code lucky-api}，运行时由 {@code lucky-ai} 提供实现。
 * 由于 AI 模块可能未部署，建议调用方使用 {@code ObjectProvider} 取用，
 * 取不到时按「AI 未接入」降级，而不是让启动失败。
 *
 * @author lucky
 */
public interface AiAssistService {

    /**
     * 同步对话
     *
     * @param command 调用请求
     * @return 回复正文、Token 用量与耗时
     */
    AiAssistResult chat(AiAssistCommand command);

    /**
     * 流式对话
     * <p>
     * 返回 traceId 便于调用方自行记录；增量内容通过回调下发。
     *
     * @param command  调用请求
     * @param listener 流式回调
     * @return 本次调用的链路标识
     */
    String stream(AiAssistCommand command, AiAssistStreamListener listener);

    /**
     * 当前是否具备可用的模型配置
     * <p>
     * 用于调用方在发起请求前做能力探测，避免把「没配模型」当成系统故障。
     */
    boolean available();

}
