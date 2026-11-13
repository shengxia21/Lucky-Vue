package com.lucky.ai.vector.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.lucky.ai.domain.AiModel;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.vector.VectorSpace;
import com.lucky.ai.vector.VectorStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 向量集合预热
 * <p>
 * 启动时为已启用的向量模型各自建好集合，让「维度不对」「向量库连不上」这类问题尽早暴露。
 * 初始化失败只记录告警，不阻断应用启动；运行期由 {@link VectorStore#ensureSpace} 兜底创建。
 *
 * @author lucky
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class VectorSchemaInitializer implements ApplicationRunner {

    private final VectorStore vectorStore;
    private final VectorProperties properties;
    private final AiModelMapper modelMapper;

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isEnabled() || !properties.isAutoInit()) {
            return;
        }
        List<AiModel> models = modelMapper.selectList(new LambdaQueryWrapper<AiModel>()
            .eq(AiModel::getModelType, "embedding")
            .eq(AiModel::getStatus, "0")
            .orderByAsc(AiModel::getSortOrder));
        if (models.isEmpty()) {
            log.info("未配置向量模型，跳过向量集合初始化");
            return;
        }

        int ready = 0;
        for (AiModel model : models) {
            if (model.getDimension() == null || model.getDimension() <= 0) {
                log.warn("向量模型缺少维度配置，跳过初始化：{}", model.getModelKey());
                continue;
            }
            try {
                VectorSpace space = VectorSpace.of(properties.getTable(), model.getModelId(), model.getDimension());
                vectorStore.ensureSpace(space);
                ready++;
            } catch (Exception e) {
                log.warn("向量集合初始化失败，知识库功能不可用：{}", e.getMessage());
            }
        }
        log.info("向量集合初始化完成：{}/{} 个向量模型", ready, models.size());
    }

}
