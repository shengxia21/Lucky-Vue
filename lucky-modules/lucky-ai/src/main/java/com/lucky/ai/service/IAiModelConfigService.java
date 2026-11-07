package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiApiKeyBo;
import com.lucky.ai.domain.bo.AiModelBo;
import com.lucky.ai.domain.bo.AiModelRouteBo;
import com.lucky.ai.domain.bo.AiProviderBo;
import com.lucky.ai.domain.vo.AiApiKeyVo;
import com.lucky.ai.domain.vo.AiModelRouteVo;
import com.lucky.ai.domain.vo.AiModelVo;
import com.lucky.ai.domain.vo.AiProviderVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

import java.util.List;

/**
 * AI 模型配置服务
 * <p>
 * 统一管理厂商、模型、密钥、路由四类配置。配置变更后自动失效模型实例缓存。
 *
 * @author lucky
 */
public interface IAiModelConfigService {

    // ------------------------------------------------------------------ 厂商

    PageResult<AiProviderVo> queryProviderPage(AiProviderBo bo, PageQuery pageQuery);

    List<AiProviderVo> queryProviderList();

    AiProviderVo queryProviderById(Long providerId);

    Boolean insertProvider(AiProviderBo bo);

    Boolean updateProvider(AiProviderBo bo);

    Boolean deleteProviderByIds(Long[] providerIds);

    // ------------------------------------------------------------------ 模型

    PageResult<AiModelVo> queryModelPage(AiModelBo bo, PageQuery pageQuery);

    List<AiModelVo> queryModelList(String modelType);

    AiModelVo queryModelById(Long modelId);

    Boolean insertModel(AiModelBo bo);

    Boolean updateModel(AiModelBo bo);

    Boolean deleteModelByIds(Long[] modelIds);

    // ------------------------------------------------------------------ 密钥

    PageResult<AiApiKeyVo> queryKeyPage(AiApiKeyBo bo, PageQuery pageQuery);

    List<AiApiKeyVo> queryKeyList(Long providerId);

    Boolean insertKey(AiApiKeyBo bo);

    Boolean updateKey(AiApiKeyBo bo);

    Boolean deleteKeyByIds(Long[] keyIds);

    // ------------------------------------------------------------------ 路由

    PageResult<AiModelRouteVo> queryRoutePage(AiModelRouteBo bo, PageQuery pageQuery);

    List<AiModelRouteVo> queryRouteList();

    Boolean insertRoute(AiModelRouteBo bo);

    Boolean updateRoute(AiModelRouteBo bo);

    Boolean deleteRouteByIds(Long[] routeIds);

}
