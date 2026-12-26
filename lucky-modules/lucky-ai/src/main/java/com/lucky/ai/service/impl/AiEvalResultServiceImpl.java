package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.vo.AiEvalResultVo;
import com.lucky.ai.mapper.AiEvalResultMapper;
import com.lucky.ai.service.IAiEvalResultService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * AI 评测结果明细服务实现
 *
 * @author lucky
 */
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiEvalResultServiceImpl implements IAiEvalResultService {

    private final AiEvalResultMapper resultMapper;

    @Override
    public PageResult<AiEvalResultVo> queryPage(Long runId, PageQuery pageQuery) {
        Page<AiEvalResultVo> page = resultMapper.selectPageResultList(pageQuery.build(), runId);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

}
