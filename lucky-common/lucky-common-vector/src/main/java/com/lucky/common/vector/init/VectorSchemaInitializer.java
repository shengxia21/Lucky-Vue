package com.lucky.common.vector.init;

import com.lucky.common.vector.config.VectorProperties;
import com.lucky.common.vector.spi.VectorSpaceProvider;

import com.lucky.common.vector.model.VectorSpace;
import com.lucky.common.vector.spi.VectorStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;

import java.util.List;

/**
 * 向量集合预热
 * <p>
 * 启动时为业务声明的向量空间各自建好集合，让「维度不对」「向量库连不上」这类问题尽早暴露。
 * 初始化失败只记录告警，不阻断应用启动；运行期由 {@link VectorStore#ensureSpace} 兜底创建。
 * <p>
 * 向量空间由 {@link VectorSpaceProvider} 提供，内核不感知模型配置来自哪张表。
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
public class VectorSchemaInitializer implements ApplicationRunner {

    private final VectorStore vectorStore;
    private final VectorProperties properties;
    private final ObjectProvider<VectorSpaceProvider> spaceProvider;

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.isEnabled() || !properties.isAutoInit()) {
            return;
        }
        VectorSpaceProvider provider = spaceProvider.getIfAvailable();
        if (provider == null) {
            log.info("未提供向量空间，跳过向量集合初始化");
            return;
        }
        List<VectorSpace> spaces = provider.vectorSpaces();
        if (spaces == null || spaces.isEmpty()) {
            log.info("未配置向量模型，跳过向量集合初始化");
            return;
        }

        int ready = 0;
        for (VectorSpace space : spaces) {
            try {
                vectorStore.ensureSpace(space);
                ready++;
            } catch (Exception e) {
                log.warn("向量集合初始化失败，知识库功能不可用：{}", e.getMessage());
            }
        }
        log.info("向量集合初始化完成：{}/{} 个向量模型", ready, spaces.size());
    }

}
