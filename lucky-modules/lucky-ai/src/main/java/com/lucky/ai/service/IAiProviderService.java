package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiProviderBo;
import com.lucky.ai.domain.vo.AiProviderVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

import java.util.List;

/**
 * AI 厂商服务
 *
 * @author lucky
 */
public interface IAiProviderService {

    /**
     * 分页查询厂商
     *
     * @param bo        查询条件
     * @param pageQuery 分页参数
     * @return 厂商分页结果
     */
    PageResult<AiProviderVo> queryPage(AiProviderBo bo, PageQuery pageQuery);

    /**
     * 查询启用状态的厂商，用于下拉选择
     *
     * @return 厂商列表
     */
    List<AiProviderVo> queryList();

    /**
     * 查询厂商详情
     *
     * @param providerId 厂商ID
     * @return 厂商详情
     */
    AiProviderVo queryById(Long providerId);

    /**
     * 新增厂商，编码不可重复
     *
     * @param bo 厂商信息
     * @return 是否成功
     */
    Boolean insert(AiProviderBo bo);

    /**
     * 修改厂商，变更后失效模型实例缓存
     *
     * @param bo 厂商信息
     * @return 是否成功
     */
    Boolean update(AiProviderBo bo);

    /**
     * 批量删除厂商，存在关联模型时拒绝删除，同时清理其下密钥
     *
     * @param providerIds 厂商ID数组
     * @return 是否成功
     */
    Boolean deleteByIds(Long[] providerIds);

}
