package com.lucky.ai.constant;

/**
 * AI 场景标识常量
 * <p>
 * 场景既是平台预置键（chat / rag / test），也允许运营在路由管理中自定义扩展，
 * 因此用常量而非枚举封闭：预置键集中在此，业务代码不再出现裸字符串。
 * <p>
 * {@code ai_model_route.scene} 与调用日志的 {@code scene} 字段均以此为准，
 * 新增预置场景时需同步提供对应的路由初始化数据，否则调用会因“场景未配置路由”失败。
 *
 * @author lucky
 */
public final class AiScenes {

    /**
     * 通用对话场景
     */
    public static final String CHAT = "chat";

    /**
     * 知识库问答场景
     */
    public static final String RAG = "rag";

    /**
     * 模型连通性测试场景，仅用于审计日志归类，不参与路由
     */
    public static final String TEST = "test";

    private AiScenes() {
    }

}
