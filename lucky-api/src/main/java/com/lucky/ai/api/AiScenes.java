package com.lucky.ai.api;

/**
 * AI 场景标识
 * <p>
 * 场景既是平台预置键（chat / rag / test），也允许运营在路由管理中自定义扩展，
 * 因此用常量而非枚举封闭。{@code ai_model_route.scene} 与调用日志的 {@code scene}
 * 字段均以此为准，新增预置场景时需同步提供对应的路由初始化数据，
 * 否则调用会因「场景未配置路由」失败。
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

    /**
     * 评测流量场景前缀
     * <p>
     * 评测调用需要沿用被测目标配置的路由场景（chat / rag 等），同时在调用日志中与生产流量区分，
     * 因此以 {@code eval:<路由场景>} 的形式标记；解析路由前用 {@link #routeScene(String)} 去掉前缀。
     */
    public static final String EVAL_PREFIX = "eval:";

    /**
     * 检索向量化场景：归属问答链路的一部分，不单独配置路由
     */
    public static final String RAG_EMBEDDING = "rag-embedding";

    private AiScenes() {
    }

    /**
     * 构造评测流量的场景标识
     *
     * @param routeScene 被测目标的路由场景
     * @return 带评测前缀的场景标识
     */
    public static String evalScene(String routeScene) {
        String route = routeScene == null ? "" : routeScene.trim();
        if (route.startsWith(EVAL_PREFIX)) {
            return route;
        }
        return EVAL_PREFIX + route;
    }

    /**
     * 判断场景是否属于评测流量
     */
    public static boolean isEval(String scene) {
        return scene != null && scene.startsWith(EVAL_PREFIX);
    }

    /**
     * 取回场景对应的路由场景：评测场景去掉前缀，普通场景原样返回
     */
    public static String routeScene(String scene) {
        if (scene == null) {
            return null;
        }
        String trimmed = scene.trim();
        return isEval(trimmed) ? trimmed.substring(EVAL_PREFIX.length()) : trimmed;
    }

}
