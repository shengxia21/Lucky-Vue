package com.lucky.ai.rag;

import cn.hutool.core.util.IdUtil;
import com.lucky.ai.support.AiModelResolver;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.ModelConfig;
import com.lucky.common.core.exception.ServiceException;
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
 *
 * @author lucky
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmbeddingService {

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
        // 索引在异步线程执行，读不到登录态，用户与部门留空
        return aiGateway.embedding(config, texts, BATCH_SIZE,
            AiCallContext.of(IdUtil.fastSimpleUUID(), SCENE)).vectors();
    }

}
