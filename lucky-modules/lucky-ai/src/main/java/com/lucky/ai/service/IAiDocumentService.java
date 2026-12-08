package com.lucky.ai.service;

import com.lucky.ai.domain.bo.AiDocumentBo;
import com.lucky.ai.domain.vo.AiDocumentVo;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * AI 知识库文档服务
 *
 * @author lucky
 */
public interface IAiDocumentService {

    /**
     * 分页查询知识库下的文档
     *
     * @param bo        查询条件
     * @param pageQuery 分页参数
     * @return 文档分页结果
     */
    PageResult<AiDocumentVo> queryPage(AiDocumentBo bo, PageQuery pageQuery);

    /**
     * 查询知识库下的文档下拉，用于选择类表单
     *
     * @param kbId 知识库ID
     * @return 文档列表
     */
    List<AiDocumentVo> queryOptionList(Long kbId);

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
    Boolean deleteById(Long docId);

    /**
     * 批量删除文档，在同一事务内清理原始文件与向量分片
     *
     * @param docIds 文档ID集合
     * @return 是否全部删除成功
     */
    Boolean deleteByIds(Long[] docIds);

}
