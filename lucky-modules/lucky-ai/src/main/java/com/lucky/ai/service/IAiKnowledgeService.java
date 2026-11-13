package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiDocumentBo;
import com.lucky.ai.domain.bo.AiKnowledgeBaseBo;
import com.lucky.ai.domain.vo.AiDocumentVo;
import com.lucky.ai.domain.vo.AiKnowledgeBaseVo;
import com.lucky.ai.rag.retrieve.RetrievedChunk;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * AI 知识库服务
 *
 * @author lucky
 */
public interface IAiKnowledgeService {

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

    /**
     * 分页查询知识库下的文档
     *
     * @param bo        查询条件
     * @param pageQuery 分页参数
     * @return 文档分页结果
     */
    PageResult<AiDocumentVo> queryDocPage(AiDocumentBo bo, PageQuery pageQuery);

    /**
     * 上传文档并异步建立索引
     *
     * @param kbId 知识库ID
     * @param file 上传文件
     * @return 是否成功
     */
    Boolean upload(Long kbId, MultipartFile file);

    /**
     * 重新解析文档，会先清空旧分片再写入
     *
     * @param docId 文档ID
     * @return 是否成功
     */
    Boolean reindex(Long docId);

    /**
     * 删除文档，同时清理原始文件与向量分片
     *
     * @param docId 文档ID
     * @return 是否成功
     */
    Boolean deleteDoc(Long docId);

    /**
     * 检索测试，按当前用户可见范围召回分片
     *
     * @param kbId  指定知识库，为空时检索全部可见知识库
     * @param query 检索内容
     * @param topK  召回数量，为空时取默认值
     * @return 召回分片列表
     */
    List<RetrievedChunk> search(Long kbId, String query, Integer topK);

}
