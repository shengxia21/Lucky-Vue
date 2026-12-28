package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiEvalDataset;
import com.lucky.ai.domain.bo.AiEvalDatasetBo;
import com.lucky.ai.domain.vo.AiAgentVo;
import com.lucky.ai.domain.vo.AiEvalDatasetVo;
import com.lucky.ai.domain.vo.AiKnowledgeBaseVo;
import com.lucky.ai.enums.EvalTargetType;
import com.lucky.ai.mapper.AiAgentMapper;
import com.lucky.ai.mapper.AiEvalCaseMapper;
import com.lucky.ai.mapper.AiEvalDatasetMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.service.IAiEvalDatasetService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.core.utils.StreamUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * AI 评测数据集服务实现
 *
 * @author lucky
 */
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiEvalDatasetServiceImpl implements IAiEvalDatasetService {

    private final AiEvalDatasetMapper datasetMapper;
    private final AiEvalCaseMapper caseMapper;
    private final AiAgentMapper agentMapper;
    private final AiKnowledgeBaseMapper knowledgeBaseMapper;

    @Override
    public PageResult<AiEvalDatasetVo> queryPage(AiEvalDatasetBo bo, PageQuery pageQuery) {
        Page<AiEvalDatasetVo> page = datasetMapper.selectPageDatasetList(pageQuery.build(), bo);
        fillCaseCount(page.getRecords());
        fillTargetName(page.getRecords());
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiEvalDatasetVo> queryList() {
        List<AiEvalDatasetVo> list = datasetMapper.selectEnabledDatasetList();
        fillCaseCount(list);
        fillTargetName(list);
        return list;
    }

    @Override
    public AiEvalDatasetVo queryById(Long datasetId) {
        AiEvalDatasetVo vo = datasetMapper.selectVoById(datasetId);
        // 详情同样回填被测对象名称：编辑弹窗的被测对象下拉只列授权过的对象，
        // 不带名称时未授权的对象在弹窗里会退化成一串ID
        if (vo != null) {
            fillTargetName(List.of(vo));
        }
        return vo;
    }

    @Override
    public Boolean insert(AiEvalDatasetBo bo) {
        // 目标类型决定执行链路，落库前先校验，避免脏数据让整批评测失败
        validateTarget(bo);
        AiEvalDataset entity = MapstructUtils.convert(bo, AiEvalDataset.class);
        return datasetMapper.insert(entity) > 0;
    }

    @Override
    public Boolean update(AiEvalDatasetBo bo) {
        validateTarget(bo);
        AiEvalDataset entity = MapstructUtils.convert(bo, AiEvalDataset.class);
        return datasetMapper.updateById(entity) > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteByIds(Long[] datasetIds) {
        List<Long> ids = Arrays.asList(datasetIds);
        // 用例脱离数据集没有意义，随数据集一起清理
        caseMapper.deleteByDatasetIds(ids);
        return datasetMapper.deleteByIds(ids) > 0;
    }

    /**
     * 校验目标配置完整性
     * <p>
     * 前端虽然做了必填，但接口可以被直接调用；缺配置的数据集在跑评测时才会逐条失败，
     * 排查成本远高于落库时就拦住。
     */
    private void validateTarget(AiEvalDatasetBo bo) {
        EvalTargetType type = EvalTargetType.of(bo.getTargetType());
        if (type == EvalTargetType.AGENT && bo.getAgentId() == null) {
            throw new ServiceException("评测目标为智能体时必须指定被测智能体");
        }
        if (type == EvalTargetType.RAG && bo.getKbId() == null) {
            throw new ServiceException("评测目标为知识库问答时必须指定被测知识库");
        }
    }

    /**
     * 填充用例数量，列表与下拉共用
     */
    private void fillCaseCount(List<AiEvalDatasetVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        List<Long> datasetIds = list.stream().map(AiEvalDatasetVo::getDatasetId).toList();
        Map<Long, Integer> countMap = caseMapper.selectCaseCountMap(datasetIds);
        list.forEach(vo -> vo.setCaseCount(countMap.getOrDefault(vo.getDatasetId(), 0)));
    }

    /**
     * 回填被测对象名称
     * <p>
     * 页面上选被测对象用的下拉只列出当前账号被授权使用的智能体与知识库（使用面口径），
     * 如果拿下拉数据去拼列表里的名称，没被授权的对象就会显示成一列 ID。
     * 管理列表的名称由后端按ID直接取，不经过授权过滤；对象已删除时留空，由页面回退显示 ID。
     */
    private void fillTargetName(List<AiEvalDatasetVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        Set<Long> agentIds = list.stream()
            .filter(vo -> EvalTargetType.AGENT == EvalTargetType.ofNullable(vo.getTargetType()))
            .map(AiEvalDatasetVo::getAgentId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Set<Long> kbIds = list.stream()
            .filter(vo -> EvalTargetType.RAG == EvalTargetType.ofNullable(vo.getTargetType()))
            .map(AiEvalDatasetVo::getKbId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        Map<Long, String> agentNames = agentIds.isEmpty() ? Map.of()
            : StreamUtils.toMap(agentMapper.selectVoByIds(agentIds), AiAgentVo::getAgentId, AiAgentVo::getAgentName);
        Map<Long, String> kbNames = kbIds.isEmpty() ? Map.of()
            : StreamUtils.toMap(knowledgeBaseMapper.selectVoByIds(kbIds),
            AiKnowledgeBaseVo::getKbId, AiKnowledgeBaseVo::getKbName);
        for (AiEvalDatasetVo vo : list) {
            EvalTargetType type = EvalTargetType.ofNullable(vo.getTargetType());
            if (type == EvalTargetType.AGENT) {
                vo.setTargetName(agentNames.get(vo.getAgentId()));
            } else if (type == EvalTargetType.RAG) {
                vo.setTargetName(kbNames.get(vo.getKbId()));
            }
        }
    }

}
