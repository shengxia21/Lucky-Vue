package com.lucky.ai.mapper;

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiDocument;
import com.lucky.ai.domain.bo.AiDocumentBo;
import com.lucky.ai.domain.vo.AiDocumentVo;
import com.lucky.common.mybatis.core.mapper.BaseMapperPlus;
import com.lucky.common.mybatis.core.query.QueryBuilder;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AI 文档数据层
 *
 * @author lucky
 */
public interface AiDocumentMapper extends BaseMapperPlus<AiDocument, AiDocumentVo> {

    /**
     * 分页查询文档列表
     *
     * @param page 分页参数
     * @param bo   查询条件
     * @return 文档分页数据
     */
    default Page<AiDocumentVo> selectPageDocList(Page<AiDocument> page, AiDocumentBo bo) {
        return this.selectVoPage(page, QueryBuilder.lambda(AiDocument.class)
            .eqIfPresent(AiDocument::getKbId, bo.getKbId())
            .likeIfText(AiDocument::getDocName, bo.getDocName())
            .eqIfText(AiDocument::getParseStatus, bo.getParseStatus())
            .orderByDesc(AiDocument::getCreateTime)
            .build());
    }

    /**
     * 查询知识库下的文档下拉，只带出选择需要的字段
     *
     * @param kbId 知识库ID
     * @return 文档列表，按名称升序
     */
    default List<AiDocumentVo> selectDocOptionList(Long kbId) {
        return this.selectVoList(QueryBuilder.lambda(AiDocument.class)
            .select(AiDocument::getDocId, AiDocument::getKbId, AiDocument::getDocName, AiDocument::getParseStatus)
            .eq(AiDocument::getKbId, kbId)
            .orderByAsc(AiDocument::getDocName)
            .build());
    }

    /**
     * 查询知识库下的全部文档
     *
     * @param kbId 知识库ID
     * @return 文档列表
     */
    default List<AiDocument> selectListByKbId(Long kbId) {
        return this.selectList(QueryBuilder.lambda(AiDocument.class)
            .eq(AiDocument::getKbId, kbId)
            .build());
    }

    /**
     * 统计各知识库的文档数量
     *
     * @param kbIds 知识库ID集合
     * @return 知识库ID与文档数量的映射
     */
    default Map<Long, Integer> selectDocCountMap(Collection<Long> kbIds) {
        if (CollUtil.isEmpty(kbIds)) {
            return Map.of();
        }
        List<Map<String, Object>> rows = this.selectMaps(QueryBuilder.lambda(AiDocument.class)
            .select(AiDocument::getKbId)
            .selectCountAll("doc_count")
            .in(AiDocument::getKbId, kbIds)
            .groupBy(AiDocument::getKbId)
            .build());
        Map<Long, Integer> countMap = new HashMap<>(rows.size());
        for (Map<String, Object> row : rows) {
            Object kbId = row.get("kb_id");
            Object count = row.get("doc_count");
            if (kbId instanceof Number id && count instanceof Number total) {
                countMap.put(id.longValue(), total.intValue());
            }
        }
        return countMap;
    }

    /**
     * 查询文档ID与名称映射，用于检索结果回填来源
     *
     * @param docIds 文档ID集合
     * @return 文档名称映射
     */
    default Map<Long, String> selectDocNameMap(Collection<Long> docIds) {
        if (CollUtil.isEmpty(docIds)) {
            return Map.of();
        }
        return this.selectList(QueryBuilder.lambda(AiDocument.class)
                .select(AiDocument::getDocId, AiDocument::getDocName)
                .in(AiDocument::getDocId, docIds)
                .build())
            .stream()
            .collect(Collectors.toMap(AiDocument::getDocId, AiDocument::getDocName, (a, b) -> a));
    }

}
