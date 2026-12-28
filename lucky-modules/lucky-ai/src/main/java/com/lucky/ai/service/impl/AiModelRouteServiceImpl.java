package com.lucky.ai.service.impl;

import java.util.ArrayList;
import com.lucky.ai.support.TextParsers;
import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.AiModelRoute;
import com.lucky.ai.cache.AiCacheInvalidator;
import com.lucky.ai.domain.bo.AiModelRouteBo;
import com.lucky.ai.domain.vo.AiModelRouteVo;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.mapper.AiModelRouteMapper;
import com.lucky.ai.service.IAiModelRouteService;
import com.lucky.ai.support.RowFillers;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.exception.ServiceException;
import com.lucky.common.core.utils.MapstructUtils;
import com.lucky.common.core.utils.StringUtils;
import com.lucky.common.mybatis.core.page.PageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AI 模型路由服务实现
 *
 * @author lucky
 */
@Slf4j
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@Service
public class AiModelRouteServiceImpl implements IAiModelRouteService {

    private final AiModelRouteMapper routeMapper;
    private final AiModelMapper modelMapper;
    private final AiCacheInvalidator cacheInvalidator;

    @Override
    public PageResult<AiModelRouteVo> queryPage(AiModelRouteBo bo, PageQuery pageQuery) {
        Page<AiModelRouteVo> page = routeMapper.selectPageRouteList(pageQuery.build(), bo);
        fillModelName(page.getRecords());
        return PageResult.build(page.getRecords(), page.getTotal());
    }

    @Override
    public List<AiModelRouteVo> queryList() {
        List<AiModelRouteVo> list = routeMapper.selectRouteList();
        fillModelName(list);
        return list;
    }

    @Override
    public Boolean insert(AiModelRouteBo bo) {
        RowFillers.assertUnique(routeMapper.countByScene(bo.getScene(), null), "场景标识", bo.getScene());
        AiModelRoute entity = MapstructUtils.convert(bo, AiModelRoute.class);
        boolean ok = routeMapper.insert(entity) > 0;
        if (ok) {
            cacheInvalidator.invalidateRoutes();
        }
        return ok;
    }

    @Override
    public Boolean update(AiModelRouteBo bo) {
        RowFillers.assertUnique(routeMapper.countByScene(bo.getScene(), bo.getRouteId()), "场景标识", bo.getScene());
        AiModelRoute entity = MapstructUtils.convert(bo, AiModelRoute.class);
        boolean ok = routeMapper.updateById(entity) > 0;
        if (ok) {
            cacheInvalidator.invalidateRoutes();
        }
        return ok;
    }

    @Override
    public Boolean deleteByIds(Long[] routeIds) {
        boolean ok = routeMapper.deleteByIds(Arrays.asList(routeIds)) > 0;
        if (ok) {
            cacheInvalidator.invalidateRoutes();
        }
        return ok;
    }

    private void fillModelName(List<AiModelRouteVo> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        // 只查当前页出现的主模型与备用模型名称，避免全表扫描
        List<Long> modelIds = new ArrayList<>();
        for (AiModelRouteVo vo : list) {
            if (vo.getPrimaryModelId() != null) {
                modelIds.add(vo.getPrimaryModelId());
            }
            modelIds.addAll(TextParsers.parseLongList(vo.getFallbackModelIds()));
        }
        Map<Long, String> modelNameMap = modelMapper.selectModelNameMap(
            modelIds.stream().distinct().toList());
        for (AiModelRouteVo vo : list) {
            vo.setPrimaryModelName(modelNameMap.get(vo.getPrimaryModelId()));
            vo.setFallbackModelNames(joinModelNames(vo.getFallbackModelIds(), modelNameMap));
        }
    }

    private String joinModelNames(String ids, Map<Long, String> nameMap) {
        if (StringUtils.isBlank(ids)) {
            return "";
        }
        return Arrays.stream(ids.split(","))
            .map(String::trim)
            .filter(StringUtils::isNotBlank)
            .map(id -> nameMap.getOrDefault(parseLong(id), id))
            .collect(Collectors.joining(","));
    }

    private Long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

}
