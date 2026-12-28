package com.lucky.ai.support;

import com.lucky.ai.context.KbVisibilityScope;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.vector.config.VectorProperties;
import com.lucky.common.vector.model.VectorSpace;
import lombok.extern.slf4j.Slf4j;

/**
 * 知识库可见性与向量空间解析
 * <p>
 * 知识库服务与文档服务原先各有一份完全相同的可见性校验与向量空间定位逻辑，
 * 文案与异常口径容易漂移，统一收口到这里：不可见等同于不存在，避免暴露资源是否存在。
 *
 * @author lucky
 */
@Slf4j
public final class KbSupport {

    private KbSupport() {
    }

    /**
     * 读取当前用户可见的知识库，不可见等同于不存在
     *
     * @param knowledgeBaseMapper 知识库数据层
     * @param kbId                知识库ID
     * @return 可见的知识库
     */
    public static AiKnowledgeBase requireVisible(AiKnowledgeBaseMapper knowledgeBaseMapper, Long kbId) {
        if (kbId == null) {
            throw new ServiceException("知识库ID不能为空");
        }
        AiKnowledgeBase base = knowledgeBaseMapper.selectVisibleKbById(kbId, KbVisibilityScope.current());
        if (base == null) {
            throw new ServiceException("知识库不存在或无访问权限：" + kbId);
        }
        return base;
    }

    /**
     * 定位知识库所属的向量空间；缺少向量模型或维度时返回 null，调用方跳过向量清理而不阻断删除
     *
     * @param vectorProperties 向量配置
     * @param base             知识库
     * @return 向量空间，无法定位时返回 null
     */
    public static VectorSpace spaceOf(VectorProperties vectorProperties, AiKnowledgeBase base) {
        try {
            return VectorSpace.of(vectorProperties.getTable(), base.getEmbeddingModelId(), base.getDimension());
        } catch (IllegalArgumentException e) {
            log.warn("知识库缺少向量模型或维度配置，跳过向量清理：kbId={}", base.getKbId());
            return null;
        }
    }

}
