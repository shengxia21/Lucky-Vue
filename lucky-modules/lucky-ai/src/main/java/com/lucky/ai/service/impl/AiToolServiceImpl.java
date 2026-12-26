package com.lucky.ai.service.impl;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.cache.AiCacheInvalidator;
import com.lucky.ai.domain.AiTool;
import com.lucky.ai.domain.bo.AiToolBo;
import com.lucky.ai.domain.vo.AiToolVo;
import com.lucky.ai.mapper.AiToolMapper;
import com.lucky.ai.service.IAiToolService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;

/**
 * AI 工具服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiToolServiceImpl implements IAiToolService {

    private final AiToolMapper toolMapper;
    private final AiCacheInvalidator cacheInvalidator;

    @Override
    public PageResult<AiToolVo> queryPage(AiToolBo bo, PageQuery pageQuery) {
        Page<AiToolVo> page = toolMapper.selectPageToolList(pageQuery.build(), bo);
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiToolVo> queryList() {
        return toolMapper.selectToolList();
    }

    @Override
    public AiToolVo queryById(Long toolId) {
        return toolMapper.selectVoById(toolId);
    }

    @Override
    public Boolean insert(AiToolBo bo) {
        checkToolCodeUnique(bo.getToolCode(), null);
        AiTool entity = MapstructUtils.convert(bo, AiTool.class);
        return toolMapper.insert(entity) > 0;
    }

    @Override
    public Boolean update(AiToolBo bo) {
        checkToolCodeUnique(bo.getToolCode(), bo.getToolId());
        AiTool entity = MapstructUtils.convert(bo, AiTool.class);
        boolean ok = toolMapper.updateById(entity) > 0;
        if (ok) {
            cacheInvalidator.invalidateTools();
        }
        return ok;
    }

    @Override
    public Boolean deleteByIds(Long[] toolIds) {
        boolean ok = toolMapper.deleteByIds(Arrays.asList(toolIds)) > 0;
        if (ok) {
            cacheInvalidator.invalidateTools();
        }
        return ok;
    }

    private void checkToolCodeUnique(String code, Long excludeId) {
        if (toolMapper.countByToolCode(code, excludeId) > 0) {
            throw new ServiceException("工具编码已存在：" + code);
        }
    }

}
