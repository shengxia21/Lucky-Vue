package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiModelBo;
import com.lucky.ai.domain.vo.AiModelVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

import java.util.List;

/**
 * AI 模型服务
 *
 * @author lucky
 */
public interface IAiModelService {

    /**
     * 分页查询模型
     *
     * @param bo        查询条件
     * @param pageQuery 分页参数
     * @return 模型分页结果
     */
    PageResult<AiModelVo> queryPage(AiModelBo bo, PageQuery pageQuery);

    /**
     * 查询启用状态的模型，用于下拉选择
     *
     * @param modelType 模型类型，为空时返回全部类型
     * @return 模型列表
     */
    List<AiModelVo> queryList(String modelType);

    /**
     * 查询当前用户可使用的模型，用于对话等消费侧下拉
     * <p>
     * 管理下拉看全量是为了配置，使用下拉必须按资源授权收窄。
     *
     * @param modelType 模型类型，为空时返回全部类型
     * @return 可使用的模型列表
     */
    List<AiModelVo> queryUsableList(String modelType);

    /**
     * 查询模型详情
     *
     * @param modelId 模型ID
     * @return 模型详情
     */
    AiModelVo queryById(Long modelId);

    /**
     * 新增模型，向量模型必须声明向量维度
     *
     * @param bo 模型信息
     * @return 是否成功
     */
    Boolean insert(AiModelBo bo);

    /**
     * 修改模型，被知识库引用的向量模型不允许修改维度；变更后失效实例缓存
     *
     * @param bo 模型信息
     * @return 是否成功
     */
    Boolean update(AiModelBo bo);

    /**
     * 批量删除模型，正被路由引用时拒绝删除
     *
     * @param modelIds 模型ID数组
     * @return 是否成功
     */
    Boolean deleteByIds(Long[] modelIds);

}
