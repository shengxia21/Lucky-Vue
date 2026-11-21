package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiEvalDataset;
import com.lucky.ai.domain.bo.AiEvalDatasetBo;
import com.lucky.ai.domain.vo.AiEvalDatasetVo;
import com.lucky.ai.enums.EvalTargetType;
import com.lucky.ai.mapper.AiEvalCaseMapper;
import com.lucky.ai.mapper.AiEvalDatasetMapper;
import com.lucky.ai.service.IAiEvalDatasetService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * AI 评测数据集服务实现
 *
 * @author lucky
 */
@RequiredArgsConstructor
@Service
public class AiEvalDatasetServiceImpl implements IAiEvalDatasetService {

    private final AiEvalDatasetMapper datasetMapper;
    private final AiEvalCaseMapper caseMapper;

    @Override
    public PageResult<AiEvalDatasetVo> queryPage(AiEvalDatasetBo bo, PageQuery pageQuery) {
        Page<AiEvalDatasetVo> page = datasetMapper.selectPageDatasetList(pageQuery.build(), bo);
        fillCaseCount(page.getRecords());
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiEvalDatasetVo> queryList() {
        List<AiEvalDatasetVo> list = datasetMapper.selectEnabledDatasetList();
        fillCaseCount(list);
        return list;
    }

    @Override
    public AiEvalDatasetVo queryById(Long datasetId) {
        return datasetMapper.selectVoById(datasetId);
    }

    @Override
    public Boolean insert(AiEvalDatasetBo bo) {
        // 目标类型决定执行链路，落库前先校验，避免脏数据让整批评测失败
        EvalTargetType.of(bo.getTargetType());
        AiEvalDataset entity = MapstructUtils.convert(bo, AiEvalDataset.class);
        return datasetMapper.insert(entity) > 0;
    }

    @Override
    public Boolean update(AiEvalDatasetBo bo) {
        EvalTargetType.of(bo.getTargetType());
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

}
