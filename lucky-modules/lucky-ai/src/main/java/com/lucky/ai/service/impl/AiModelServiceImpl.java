package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiModel;
import com.lucky.ai.domain.bo.AiModelBo;
import com.lucky.ai.domain.vo.AiModelVo;
import com.lucky.ai.enums.AiModelType;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.mapper.AiModelRouteMapper;
import com.lucky.ai.mapper.AiProviderMapper;
import com.lucky.ai.quota.ModelPriceCache;
import com.lucky.ai.service.IAiModelService;
import com.lucky.ai.support.ResourceGrantChecker;
import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * AI 模型服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class AiModelServiceImpl implements IAiModelService {

    private final AiModelMapper modelMapper;
    private final AiProviderMapper providerMapper;
    private final AiModelRouteMapper routeMapper;
    private final AiKnowledgeBaseMapper knowledgeBaseMapper;
    private final ChatModelFactory chatModelFactory;
    private final ResourceGrantChecker resourceGrantChecker;
    private final ModelPriceCache modelPriceCache;

    @Override
    public PageResult<AiModelVo> queryPage(AiModelBo bo, PageQuery pageQuery) {
        Page<AiModelVo> page = modelMapper.selectPageModelList(pageQuery.build(), bo);
        fillProviderName(page.getRecords());
        fillGranted(page.getRecords());
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiModelVo> queryList(String modelType) {
        List<AiModelVo> list = modelMapper.selectModelList(modelType);
        fillProviderName(list);
        return list;
    }

    @Override
    public List<AiModelVo> queryUsableList(String modelType) {
        // 消费侧下拉：只给当前用户被授权的模型，避免选中后才在调用链被拒
        List<AiModelVo> list = queryList(modelType);
        if (list.isEmpty()) {
            return list;
        }
        Set<Long> accessible = resourceGrantChecker.filterAccessible(
            ResourceGrantType.MODEL, list.stream().map(AiModelVo::getModelId).toList());
        if (accessible.size() == list.size()) {
            return list;
        }
        return list.stream().filter(vo -> accessible.contains(vo.getModelId())).toList();
    }

    @Override
    public AiModelVo queryById(Long modelId) {
        return modelMapper.selectVoById(modelId);
    }

    @Override
    public Boolean insert(AiModelBo bo) {
        // 非法类型必须在落库前拦住：否则维度校验会被跳过，问题推迟到建知识库才暴露
        bo.setModelType(AiModelType.of(bo.getModelType()).getCode());
        checkDimension(bo);
        normalizeByType(bo);
        AiModel entity = MapstructUtils.convert(bo, AiModel.class);
        return modelMapper.insert(entity) > 0;
    }

    @Override
    public Boolean update(AiModelBo bo) {
        bo.setModelType(AiModelType.of(bo.getModelType()).getCode());
        checkDimension(bo);
        normalizeByType(bo);
        AiModel entity = MapstructUtils.convert(bo, AiModel.class);
        boolean ok = modelMapper.updateById(entity) > 0;
        evictModels();
        return ok;
    }

    @Override
    public Boolean deleteByIds(Long[] modelIds) {
        if (routeMapper.countByPrimaryModelIds(Arrays.asList(modelIds)) > 0) {
            throw new ServiceException("模型正被路由配置引用，无法删除");
        }
        boolean ok = modelMapper.deleteByIds(Arrays.asList(modelIds)) > 0;
        evictModels();
        return ok;
    }

    /**
     * 模型配置变更后的统一失效入口
     * <p>
     * 两个缓存必须一起清：实例缓存决定「用哪个模型」，单价缓存决定「算多少钱」。
     * 只清前者会让调价后的成本一直按旧价累计，且不会报错——这类偏差最难发现。
     */
    private void evictModels() {
        chatModelFactory.evictAll();
        modelPriceCache.evictAll();
        log.info("AI 模型配置发生变更，已清空实例缓存与计价缓存");
    }

    private void fillProviderName(List<AiModelVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Map<Long, String> nameMap = providerMapper.selectProviderNameMap();
        list.forEach(vo -> vo.setProviderName(nameMap.get(vo.getProviderId())));
    }

    /**
     * 回填当前账号的使用授权结论
     * <p>
     * 管理列表按菜单权限看全量，资源授权只约束使用面，两者并行。
     * 授权结论随行返回，页面才能明确区分「我能配置，但没被授权使用」。
     */
    private void fillGranted(List<AiModelVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Set<Long> granted = resourceGrantChecker.filterAccessible(
            ResourceGrantType.MODEL, list.stream().map(AiModelVo::getModelId).toList());
        list.forEach(vo -> vo.setGranted(granted.contains(vo.getModelId())));
    }

    /**
     * 按模型类型裁剪互斥字段
     * <p>
     * 页面上切换类型只会隐藏输入项，字段值仍留在表单里：新增向量模型时上下文、温度等
     * 还带着对话模型的默认值，随表单一起提交就会被写进库；把已有模型从对话改为向量时，
     * 旧的对话参数也会一直留在行里。这里统一按类型清空，保证一行只带它用得上的参数。
     * 对应的实体字段声明了 ALWAYS 策略，置空才能真正落成 NULL。
     */
    private void normalizeByType(AiModelBo bo) {
        if (AiModelType.EMBEDDING.is(bo.getModelType())) {
            bo.setContextWindow(null);
            bo.setMaxTokens(null);
            bo.setTemperature(null);
            bo.setSupportStream(null);
            bo.setSupportTool(null);
            bo.setSupportVision(null);
            return;
        }
        bo.setDimension(null);
    }

    /**
     * 向量模型的维度是知识库建库与向量表写入的前提，缺失会导致上传文档时才失败，因此在保存时前置校验。
     * 维度一旦被知识库使用就不能再改：向量表按模型固定维度，改动会让存量分片全部无法写入。
     */
    private void checkDimension(AiModelBo bo) {
        if (!AiModelType.EMBEDDING.is(bo.getModelType())) {
            return;
        }
        if (bo.getDimension() == null || bo.getDimension() <= 0) {
            throw new ServiceException("向量模型必须填写向量维度，且需与模型实际输出维度一致");
        }
        if (bo.getModelId() == null) {
            return;
        }
        AiModel existing = modelMapper.selectById(bo.getModelId());
        if (existing == null || Objects.equals(existing.getDimension(), bo.getDimension())) {
            return;
        }
        long used = knowledgeBaseMapper.countByEmbeddingModelId(bo.getModelId());
        if (used > 0) {
            throw new ServiceException("该向量模型已被 " + used + " 个知识库使用，向量维度不可修改");
        }
    }

}
