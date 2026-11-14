package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiApiKey;
import com.lucky.ai.domain.AiModel;
import com.lucky.ai.domain.AiModelRoute;
import com.lucky.ai.domain.AiProvider;
import com.lucky.ai.domain.bo.AiApiKeyBo;
import com.lucky.ai.domain.bo.AiModelBo;
import com.lucky.ai.domain.bo.AiModelRouteBo;
import com.lucky.ai.domain.bo.AiProviderBo;
import com.lucky.ai.domain.vo.AiApiKeyVo;
import com.lucky.ai.domain.vo.AiModelRouteVo;
import com.lucky.ai.domain.vo.AiModelVo;
import com.lucky.ai.domain.vo.AiProviderVo;
import com.lucky.ai.enums.AiModelType;
import com.lucky.ai.mapper.AiApiKeyMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.mapper.AiModelRouteMapper;
import com.lucky.ai.mapper.AiProviderMapper;
import com.lucky.ai.service.IAiModelConfigService;
import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * AI 模型配置服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class AiModelConfigServiceImpl implements IAiModelConfigService {

    private final AiProviderMapper providerMapper;
    private final AiModelMapper modelMapper;
    private final AiApiKeyMapper apiKeyMapper;
    private final AiModelRouteMapper routeMapper;
    private final AiKnowledgeBaseMapper knowledgeBaseMapper;
    private final ChatModelFactory chatModelFactory;

    // ------------------------------------------------------------------ 厂商

    @Override
    public PageResult<AiProviderVo> queryProviderPage(AiProviderBo bo, PageQuery pageQuery) {
        Page<AiProviderVo> page = providerMapper.selectPageProviderList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiProviderVo> queryProviderList() {
        return providerMapper.selectProviderList();
    }

    @Override
    public AiProviderVo queryProviderById(Long providerId) {
        return providerMapper.selectVoById(providerId);
    }

    @Override
    public Boolean insertProvider(AiProviderBo bo) {
        checkProviderCodeUnique(bo.getProviderCode(), null);
        AiProvider entity = MapstructUtils.convert(bo, AiProvider.class);
        return providerMapper.insert(entity) > 0;
    }

    @Override
    public Boolean updateProvider(AiProviderBo bo) {
        checkProviderCodeUnique(bo.getProviderCode(), bo.getProviderId());
        AiProvider entity = MapstructUtils.convert(bo, AiProvider.class);
        boolean ok = providerMapper.updateById(entity) > 0;
        evictModels();
        return ok;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteProviderByIds(Long[] providerIds) {
        List<Long> ids = Arrays.asList(providerIds);
        if (modelMapper.countByProviderIds(ids) > 0) {
            throw new ServiceException("该厂商下仍有模型配置，无法删除");
        }
        apiKeyMapper.deleteByProviderIds(ids);
        return providerMapper.deleteByIds(ids) > 0;
    }

    // ------------------------------------------------------------------ 模型

    @Override
    public PageResult<AiModelVo> queryModelPage(AiModelBo bo, PageQuery pageQuery) {
        Page<AiModelVo> page = modelMapper.selectPageModelList(pageQuery.build(), bo);
        fillProviderName(page.getRecords());
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiModelVo> queryModelList(String modelType) {
        List<AiModelVo> list = modelMapper.selectModelList(modelType);
        fillProviderName(list);
        return list;
    }

    @Override
    public AiModelVo queryModelById(Long modelId) {
        return modelMapper.selectVoById(modelId);
    }

    @Override
    public Boolean insertModel(AiModelBo bo) {
        // 非法类型必须在落库前拦住：否则维度校验会被跳过，问题推迟到建知识库才暴露
        bo.setModelType(AiModelType.of(bo.getModelType()).getCode());
        checkDimension(bo);
        AiModel entity = MapstructUtils.convert(bo, AiModel.class);
        return modelMapper.insert(entity) > 0;
    }

    @Override
    public Boolean updateModel(AiModelBo bo) {
        bo.setModelType(AiModelType.of(bo.getModelType()).getCode());
        checkDimension(bo);
        AiModel entity = MapstructUtils.convert(bo, AiModel.class);
        boolean ok = modelMapper.updateById(entity) > 0;
        evictModels();
        return ok;
    }

    @Override
    public Boolean deleteModelByIds(Long[] modelIds) {
        if (routeMapper.countByPrimaryModelIds(Arrays.asList(modelIds)) > 0) {
            throw new ServiceException("模型正被路由配置引用，无法删除");
        }
        boolean ok = modelMapper.deleteByIds(Arrays.asList(modelIds)) > 0;
        evictModels();
        return ok;
    }

    // ------------------------------------------------------------------ 密钥

    @Override
    public PageResult<AiApiKeyVo> queryKeyPage(AiApiKeyBo bo, PageQuery pageQuery) {
        Page<AiApiKey> page = apiKeyMapper.selectPageKeyList(pageQuery.build(), bo);
        List<AiApiKeyVo> records = page.getRecords().stream()
            .map(this::toKeyVo)
            .toList();
        fillProviderNameForKeys(records);
        return PageResult.build(records, page.getTotal());
    }

    @Override
    public List<AiApiKeyVo> queryKeyList(Long providerId) {
        return apiKeyMapper.selectKeyList(providerId).stream().map(this::toKeyVo).toList();
    }

    @Override
    public Boolean insertKey(AiApiKeyBo bo) {
        if (StringUtils.isBlank(bo.getApiKey())) {
            throw new ServiceException("密钥不能为空");
        }
        AiApiKey entity = MapstructUtils.convert(bo, AiApiKey.class);
        return apiKeyMapper.insert(entity) > 0;
    }

    @Override
    public Boolean updateKey(AiApiKeyBo bo) {
        AiApiKey entity = MapstructUtils.convert(bo, AiApiKey.class);
        if (StringUtils.isBlank(bo.getApiKey())) {
            entity.setApiKey(null);
        }
        boolean ok = apiKeyMapper.updateById(entity) > 0;
        evictModels();
        return ok;
    }

    @Override
    public Boolean deleteKeyByIds(Long[] keyIds) {
        boolean ok = apiKeyMapper.deleteByIds(Arrays.asList(keyIds)) > 0;
        evictModels();
        return ok;
    }

    // ------------------------------------------------------------------ 路由

    @Override
    public PageResult<AiModelRouteVo> queryRoutePage(AiModelRouteBo bo, PageQuery pageQuery) {
        Page<AiModelRouteVo> page = routeMapper.selectPageRouteList(pageQuery.build(), bo);
        fillRouteModelName(page.getRecords());
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiModelRouteVo> queryRouteList() {
        List<AiModelRouteVo> list = routeMapper.selectRouteList();
        fillRouteModelName(list);
        return list;
    }

    @Override
    public Boolean insertRoute(AiModelRouteBo bo) {
        checkSceneUnique(bo.getScene(), null);
        AiModelRoute entity = MapstructUtils.convert(bo, AiModelRoute.class);
        return routeMapper.insert(entity) > 0;
    }

    @Override
    public Boolean updateRoute(AiModelRouteBo bo) {
        checkSceneUnique(bo.getScene(), bo.getRouteId());
        AiModelRoute entity = MapstructUtils.convert(bo, AiModelRoute.class);
        return routeMapper.updateById(entity) > 0;
    }

    @Override
    public Boolean deleteRouteByIds(Long[] routeIds) {
        return routeMapper.deleteByIds(Arrays.asList(routeIds)) > 0;
    }

    // ------------------------------------------------------------------ 私有方法

    private void evictModels() {
        chatModelFactory.evictAll();
        log.info("AI 模型配置发生变更，已清空实例缓存");
    }

    private void checkProviderCodeUnique(String code, Long excludeId) {
        if (providerMapper.countByProviderCode(code, excludeId) > 0) {
            throw new ServiceException("厂商编码已存在：" + code);
        }
    }

    private void checkSceneUnique(String scene, Long excludeId) {
        if (routeMapper.countByScene(scene, excludeId) > 0) {
            throw new ServiceException("场景标识已存在：" + scene);
        }
    }

    private AiApiKeyVo toKeyVo(AiApiKey entity) {
        AiApiKeyVo vo = MapstructUtils.convert(entity, AiApiKeyVo.class);
        if (vo != null) {
            vo.setMaskedKey(mask(entity.getApiKey()));
        }
        return vo;
    }

    private String mask(String key) {
        if (StringUtils.isBlank(key)) {
            return "";
        }
        if (key.length() <= 8) {
            return "****";
        }
        return key.substring(0, 4) + "****" + key.substring(key.length() - 4);
    }

    private void fillProviderName(List<AiModelVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Map<Long, String> nameMap = providerNameMap();
        list.forEach(vo -> vo.setProviderName(nameMap.get(vo.getProviderId())));
    }

    private void fillProviderNameForKeys(List<AiApiKeyVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Map<Long, String> nameMap = providerNameMap();
        list.forEach(vo -> vo.setProviderName(nameMap.get(vo.getProviderId())));
    }

    private Map<Long, String> providerNameMap() {
        return providerMapper.selectProviderNameMap();
    }

    private void fillRouteModelName(List<AiModelRouteVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Map<Long, String> modelNameMap = modelMapper.selectModelNameMap();
        for (AiModelRouteVo vo : list) {
            vo.setPrimaryModelName(modelNameMap.get(vo.getPrimaryModelId()));
            vo.setFallbackModelNames(joinModelNames(vo.getFallbackModelIds(), modelNameMap));
        }
    }

    private String joinModelNames(String ids, Map<Long, String> nameMap) {
        if (StringUtils.isBlank(ids)) {
            return "";
        }
        return Arrays.stream(ids.split(","))
            .map(String::trim)
            .filter(StringUtils::isNotBlank)
            .map(id -> nameMap.getOrDefault(parseLong(id), id))
            .collect(Collectors.joining(","));
    }

    private Long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return -1L;
        }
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
