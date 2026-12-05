package com.lucky.ai.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lucky.ai.domain.bo.AiModelBo;
import com.lucky.ai.domain.vo.AiModelVo;
import com.lucky.ai.enums.ResourceGrantType;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.mapper.AiModelRouteMapper;
import com.lucky.ai.mapper.AiProviderMapper;
import com.lucky.ai.quota.ModelPriceCache;
import com.lucky.ai.support.ResourceGrantChecker;
import com.lucky.common.ai.factory.ChatModelFactory;
import com.lucky.common.mybatis.core.page.PageQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * 模型管理列表的授权标注
 * <p>
 * 管理列表不按授权过滤，但要把「当前账号能不能用」随行带出来，
 * 否则页面无法区分「能配置但没被授权使用」的模型，要到调用时才报错。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiModelServiceImplTest {

    @Mock
    private AiModelMapper modelMapper;
    @Mock
    private AiProviderMapper providerMapper;
    @Mock
    private AiModelRouteMapper routeMapper;
    @Mock
    private AiKnowledgeBaseMapper knowledgeBaseMapper;
    @Mock
    private ChatModelFactory chatModelFactory;
    @Mock
    private ResourceGrantChecker resourceGrantChecker;
    @Mock
    private ModelPriceCache modelPriceCache;

    @InjectMocks
    private AiModelServiceImpl modelService;

    @Test
    @DisplayName("列表：全量返回，授权结论随行标注，未获授权的模型标记为 false")
    void queryPageFillsGranted() {
        Page<AiModelVo> page = new Page<>();
        page.setRecords(List.of(model(1L), model(2L), model(3L)));
        when(modelMapper.selectPageModelList(any(), any())).thenReturn(page);
        when(providerMapper.selectProviderNameMap()).thenReturn(Map.of());
        when(resourceGrantChecker.filterAccessible(ResourceGrantType.MODEL, List.of(1L, 2L, 3L))).thenReturn(Set.of(1L, 3L));

        List<AiModelVo> rows = modelService.queryPage(new AiModelBo(), new PageQuery(10, 1)).getRows().stream().toList();

        // 列表本身不因授权收窄，收窄只发生在使用面的下拉
        assertThat(rows).hasSize(3);
        assertThat(rows).extracting(AiModelVo::getGranted).containsExactly(true, false, true);
    }

    private AiModelVo model(Long modelId) {
        AiModelVo vo = new AiModelVo();
        vo.setModelId(modelId);
        vo.setProviderId(5L);
        return vo;
    }

}
