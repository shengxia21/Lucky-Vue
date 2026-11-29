package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiKnowledgeBaseBo;
import com.lucky.ai.domain.vo.AiKnowledgeBaseVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;

import java.util.List;

/**
 * AI 知识库服务
 * <p>
 * 只负责知识库本身的配置，文档的上传、重建索引与删除由 {@link IAiDocumentService} 维护。
 *
 * @author lucky
 */
public interface IAiKnowledgeBaseService {

    /**
     * 分页查询知识库
     *
     * @param bo        查询条件
     * @param pageQuery 分页参数
     * @return 知识库分页结果
     */
    PageResult<AiKnowledgeBaseVo> queryPage(AiKnowledgeBaseBo bo, PageQuery pageQuery);

    /**
     * 查询启用状态的知识库，用于下拉选择
     *
     * @return 知识库列表
     */
    List<AiKnowledgeBaseVo> queryList();

    /**
     * 查询当前用户可使用的知识库，用于问答、Agent 配置等消费侧下拉
     * <p>
     * 与 {@link #queryList()} 的区别：这里在可见范围之外再叠加资源授权，
     * 只返回当前用户真正可以使用的知识库。
     *
     * @return 可使用的知识库列表
     */
    List<AiKnowledgeBaseVo> queryUsableList();

    /**
     * 查询知识库详情
     *
     * @param kbId 知识库ID
     * @return 知识库详情
     */
    AiKnowledgeBaseVo queryById(Long kbId);

    /**
     * 新增知识库，向量维度取自所选向量模型
     *
     * @param bo 知识库信息
     * @return 是否成功
     */
    Boolean insert(AiKnowledgeBaseBo bo);

    /**
     * 修改知识库，向量模型创建后不可变更
     *
     * @param bo 知识库信息
     * @return 是否成功
     */
    Boolean update(AiKnowledgeBaseBo bo);

    /**
     * 批量删除知识库，级联删除文档、原始文件与向量分片
     *
     * @param kbIds 知识库ID数组
     * @return 是否成功
     */
    Boolean deleteByIds(Long[] kbIds);

}
