package com.lucky.ai.rag.vector;

import com.lucky.ai.domain.AiModel;
import com.lucky.ai.enums.AiModelType;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.common.vector.model.VectorSpace;
import com.lucky.common.vector.config.VectorProperties;
import com.lucky.common.vector.spi.VectorSpaceProvider;
import com.lucky.ai.config.ConditionalOnAiEnabled;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 向量空间提供者
 * <p>
 * 把向量模型的启用状态与维度配置翻译成内核需要的 {@link VectorSpace}，
 * 让向量库内核在启动预热时不需要知道 {@code ai_model} 表的存在。
 * 维度缺失的模型只记录告警并跳过，不影响其他模型建表。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Component
@RequiredArgsConstructor
public class EmbeddingVectorSpaceProvider implements VectorSpaceProvider {

    private final AiModelMapper modelMapper;
    private final VectorProperties vectorProperties;

    @Override
    public List<VectorSpace> vectorSpaces() {
        List<AiModel> models = modelMapper.selectEnabledModelList(AiModelType.EMBEDDING.getCode());
        List<VectorSpace> spaces = new ArrayList<>(models.size());
        for (AiModel model : models) {
            if (model.getDimension() == null || model.getDimension() <= 0) {
                log.warn("向量模型缺少维度配置，跳过初始化：{}", model.getModelKey());
                continue;
            }
            try {
                spaces.add(VectorSpace.of(vectorProperties.getTable(), model.getModelId(), model.getDimension()));
            } catch (IllegalArgumentException e) {
                log.warn("向量空间配置非法，跳过初始化：{} reason={}", model.getModelKey(), e.getMessage());
            }
        }
        return spaces;
    }

}
