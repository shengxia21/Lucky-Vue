package com.lucky.ai.rag;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.hutool.core.util.IdUtil;
import com.lucky.ai.api.AiScenes;
import com.lucky.ai.support.AiModelResolver;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiCallContextHolder;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.rag.retrieve.EmbeddingProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 向量化服务
 * <p>
 * 只做「模型ID + 文本」到内核调用的翻译：模型配置由 {@link AiModelResolver} 解析，
 * 实际调用统一走 {@link AiGateway}，以保证用量计量与异常收敛，业务层不直接持有模型实例。
 * 各厂商对单次请求的文本条数有限制（常见为 10 条），分批由网关完成。
 * <p>
 * 同时作为 {@link EmbeddingProvider} 的实现供 RAG 内核调用，
 * 使检索算法不依赖模型解析与计量逻辑。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Service
@RequiredArgsConstructor
public class EmbeddingService implements EmbeddingProvider {

    private static final int BATCH_SIZE = 10;
    private static final String SCENE = "rag-embedding";

    private final AiModelResolver modelResolver;
    private final AiGateway aiGateway;

    /**
     * 单条文本向量化
     */
    public float[] embed(Long modelId, String text) {
        List<float[]> vectors = embedAll(modelId, List.of(text));
        if (vectors.isEmpty()) {
            throw new ServiceException("向量化失败，模型未返回结果");
        }
        return vectors.get(0);
    }

    /**
     * 批量向量化
     *
     * @param modelId 向量模型ID
     * @param texts   文本列表
     */
    public List<float[]> embedAll(Long modelId, List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        ModelConfig config = modelResolver.buildConfig(modelId);
        if (config == null) {
            throw new ServiceException("向量模型不可用，请检查模型、厂商与密钥状态：" + modelId);
        }
        return aiGateway.embedding(config, texts, BATCH_SIZE, currentContext()).vectors();
    }

    /**
     * 构建向量化调用上下文
     * <p>
     * 检索阶段的向量化属于上游问答链路的一部分，必须复用同一个 traceId 与请求用户，
     * 否则调用日志里问答与向量化两条记录无法关联，用户信息也会丢失。
     * 文档索引等后台流程没有请求上下文，此时才退化为独立链路。
     */
    private AiCallContext currentContext() {
        AiCallContext current = AiCallContextHolder.get();
        if (current != null) {
            return AiCallContext.of(current.traceId(), embeddingScene(current.scene()),
                current.userId(), current.deptId());
        }
        return AiCallContext.of(IdUtil.fastSimpleUUID(), SCENE);
    }

    /**
     * 向量化场景：上游是评测流量（scene 带 eval: 前缀）时保留评测标记，
     * 否则评测检索的向量化调用会被当成生产流量计入配额与生产概览统计。
     */
    private String embeddingScene(String upstreamScene) {
        return AiScenes.isEval(upstreamScene) ? AiScenes.evalScene(SCENE) : SCENE;
    }

}
