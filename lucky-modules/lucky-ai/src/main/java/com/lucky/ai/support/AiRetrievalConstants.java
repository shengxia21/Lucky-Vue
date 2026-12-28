package com.lucky.ai.support;

/**
 * 检索、对话与知识库相关的默认参数
 * <p>
 * 这些取值原先散落在对话、知识库问答、智能体装配、评测与索引服务里，
 * 同一含义（如默认召回条数、SSE 超时）在不同服务里各写一份，改一处容易漏掉另一处。
 *
 * @author lucky
 */
public final class AiRetrievalConstants {

    /**
     * 检索返回条数默认值
     */
    public static final int DEFAULT_TOP_K = 5;

    /**
     * 检索返回条数上限，防止调用方传入过大值拖垮向量查询
     */
    public static final int MAX_TOP_K = 20;

    /**
     * 拼装提示词时参考资料的最大字符数
     */
    public static final int MAX_CONTEXT_CHARS = 6000;

    /**
     * 对话与知识库问答 SSE 连接超时（毫秒）
     */
    public static final long SSE_TIMEOUT_MILLIS = 5 * 60_000L;

    /**
     * 智能体对话 SSE 连接超时（毫秒）：工具多轮调用耗时更长
     */
    public static final long AGENT_SSE_TIMEOUT_MILLIS = 10 * 60_000L;

    /**
     * 知识库分片大小默认值
     */
    public static final int DEFAULT_CHUNK_SIZE = 500;

    /**
     * 知识库分片重叠默认值
     */
    public static final int DEFAULT_CHUNK_OVERLAP = 80;

    private AiRetrievalConstants() {
    }

}
