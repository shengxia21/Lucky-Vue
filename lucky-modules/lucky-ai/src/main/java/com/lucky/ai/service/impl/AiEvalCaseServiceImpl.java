package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiEvalCase;
import com.lucky.ai.domain.bo.AiEvalCaseBo;
import com.lucky.ai.domain.vo.AiEvalCaseVo;
import com.lucky.ai.mapper.AiEvalCaseMapper;
import com.lucky.ai.service.IAiEvalCaseService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Arrays;

/**
 * AI 评测用例服务实现
 *
 * @author lucky
 */
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiEvalCaseServiceImpl implements IAiEvalCaseService {

    private final AiEvalCaseMapper caseMapper;

    @Override
    public PageResult<AiEvalCaseVo> queryPage(AiEvalCaseBo bo, PageQuery pageQuery) {
        Page<AiEvalCaseVo> page = caseMapper.selectPageCaseList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public Boolean insert(AiEvalCaseBo bo) {
        AiEvalCase entity = MapstructUtils.convert(bo, AiEvalCase.class);
        return caseMapper.insert(entity) > 0;
    }

    @Override
    public Boolean update(AiEvalCaseBo bo) {
        AiEvalCase entity = MapstructUtils.convert(bo, AiEvalCase.class);
        return caseMapper.updateById(entity) > 0;
    }

    @Override
    public Boolean deleteByIds(Long[] caseIds) {
        return caseMapper.deleteByIds(Arrays.asList(caseIds)) > 0;
    }

}
