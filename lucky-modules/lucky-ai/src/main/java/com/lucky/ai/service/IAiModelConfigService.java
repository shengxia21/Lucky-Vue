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

    /**
     * 分页查询厂商
     *
     * @param bo        查询条件
     * @param pageQuery 分页参数
     * @return 厂商分页结果
     */
    PageResult<AiProviderVo> queryProviderPage(AiProviderBo bo, PageQuery pageQuery);

    /**
     * 查询启用状态的厂商，用于下拉选择
     *
     * @return 厂商列表
     */
    List<AiProviderVo> queryProviderList();

    /**
     * 查询厂商详情
     *
     * @param providerId 厂商ID
     * @return 厂商详情
     */
    AiProviderVo queryProviderById(Long providerId);

    /**
     * 新增厂商，编码不可重复
     *
     * @param bo 厂商信息
     * @return 是否成功
     */
    Boolean insertProvider(AiProviderBo bo);

    /**
     * 修改厂商，变更后失效模型实例缓存
     *
     * @param bo 厂商信息
     * @return 是否成功
     */
    Boolean updateProvider(AiProviderBo bo);

    /**
     * 批量删除厂商，存在关联模型时拒绝删除
     *
     * @param providerIds 厂商ID数组
     * @return 是否成功
     */
    Boolean deleteProviderByIds(Long[] providerIds);

    // ------------------------------------------------------------------ 模型

    /**
     * 分页查询模型
     *
     * @param bo        查询条件
     * @param pageQuery 分页参数
     * @return 模型分页结果
     */
    PageResult<AiModelVo> queryModelPage(AiModelBo bo, PageQuery pageQuery);

    /**
     * 查询启用状态的模型，用于下拉选择
     *
     * @param modelType 模型类型，为空时返回全部类型
     * @return 模型列表
     */
    List<AiModelVo> queryModelList(String modelType);

    /**
     * 查询模型详情
     *
     * @param modelId 模型ID
     * @return 模型详情
     */
    AiModelVo queryModelById(Long modelId);

    /**
     * 新增模型，向量模型必须声明向量维度
     *
     * @param bo 模型信息
     * @return 是否成功
     */
    Boolean insertModel(AiModelBo bo);

    /**
     * 修改模型，被知识库引用的向量模型不允许修改维度；变更后失效实例缓存
     *
     * @param bo 模型信息
     * @return 是否成功
     */
    Boolean updateModel(AiModelBo bo);

    /**
     * 批量删除模型，正被路由引用时拒绝删除
     *
     * @param modelIds 模型ID数组
     * @return 是否成功
     */
    Boolean deleteModelByIds(Long[] modelIds);

    // ------------------------------------------------------------------ 密钥

    /**
     * 分页查询密钥，返回值中的密钥内容已脱敏
     *
     * @param bo        查询条件
     * @param pageQuery 分页参数
     * @return 密钥分页结果
     */
    PageResult<AiApiKeyVo> queryKeyPage(AiApiKeyBo bo, PageQuery pageQuery);

    /**
     * 查询厂商下的启用密钥
     *
     * @param providerId 厂商ID
     * @return 密钥列表
     */
    List<AiApiKeyVo> queryKeyList(Long providerId);

    /**
     * 新增密钥
     *
     * @param bo 密钥信息
     * @return 是否成功
     */
    Boolean insertKey(AiApiKeyBo bo);

    /**
     * 修改密钥，未传密钥内容时保留原值；变更后失效实例缓存
     *
     * @param bo 密钥信息
     * @return 是否成功
     */
    Boolean updateKey(AiApiKeyBo bo);

    /**
     * 批量删除密钥
     *
     * @param keyIds 密钥ID数组
     * @return 是否成功
     */
    Boolean deleteKeyByIds(Long[] keyIds);

    // ------------------------------------------------------------------ 路由

    /**
     * 分页查询路由
     *
     * @param bo        查询条件
     * @param pageQuery 分页参数
     * @return 路由分页结果
     */
    PageResult<AiModelRouteVo> queryRoutePage(AiModelRouteBo bo, PageQuery pageQuery);

    /**
     * 查询启用状态的路由，用于对话页场景切换
     *
     * @return 路由列表
     */
    List<AiModelRouteVo> queryRouteList();

    /**
     * 新增路由，场景标识不可重复
     *
     * @param bo 路由信息
     * @return 是否成功
     */
    Boolean insertRoute(AiModelRouteBo bo);

    /**
     * 修改路由
     *
     * @param bo 路由信息
     * @return 是否成功
     */
    Boolean updateRoute(AiModelRouteBo bo);

    /**
     * 批量删除路由
     *
     * @param routeIds 路由ID数组
     * @return 是否成功
     */
    Boolean deleteRouteByIds(Long[] routeIds);

}
