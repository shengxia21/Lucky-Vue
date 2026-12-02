package com.lucky.ai.quota;

import com.lucky.ai.domain.AiModel;
import com.lucky.ai.mapper.AiModelMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 模型计价缓存
 * <p>
 * 这里锁定两件事：计价口径（输入/输出分别按千 Token 单价相加），
 * 以及「清缓存后必须按新价计算」——调价不生效是静默偏差，只能靠这个用例兜住。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class ModelPriceCacheTest {

    @Mock
    private AiModelMapper modelMapper;

    @InjectMocks
    private ModelPriceCache priceCache;

    @Test
    @DisplayName("按千 Token 单价分别计算输入与输出，并命中缓存不重复查库")
    void calculatesCostAndCachesPrice() {
        when(modelMapper.selectById(1L)).thenReturn(model("0.002", "0.008"));

        assertThat(priceCache.cost(1L, 1000, 500)).isEqualByComparingTo("0.006");
        assertThat(priceCache.cost(1L, 1000, 500)).isEqualByComparingTo("0.006");
        verify(modelMapper, times(1)).selectById(1L);
    }

    @Test
    @DisplayName("调价后清缓存，立即按新价计算")
    void recalculatesAfterEvict() {
        when(modelMapper.selectById(2L)).thenReturn(model("0.002", "0.008"));
        assertThat(priceCache.cost(2L, 1000, 500)).isEqualByComparingTo("0.006");

        when(modelMapper.selectById(2L)).thenReturn(model("0.004", "0.016"));
        priceCache.evict(2L);

        assertThat(priceCache.cost(2L, 1000, 500)).isEqualByComparingTo("0.012");
        verify(modelMapper, times(2)).selectById(2L);
    }

    @Test
    @DisplayName("evictAll 后所有模型都重新回源")
    void evictAllForcesReload() {
        when(modelMapper.selectById(3L)).thenReturn(model("0.001", "0.002"));
        assertThat(priceCache.cost(3L, 1000, 1000)).isEqualByComparingTo("0.003");

        priceCache.evictAll();
        priceCache.cost(3L, 1000, 1000);

        verify(modelMapper, times(2)).selectById(3L);
    }

    @Test
    @DisplayName("模型不存在或未配置单价时按 0 计，不影响调用主流程")
    void zeroWhenModelMissingOrPriceAbsent() {
        when(modelMapper.selectById(4L)).thenReturn(null);
        assertThat(priceCache.cost(4L, 1000, 1000)).isEqualByComparingTo("0");

        when(modelMapper.selectById(5L)).thenReturn(model(null, null));
        assertThat(priceCache.cost(5L, 1000, 1000)).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("模型ID为空时不查库，直接返回 0")
    void zeroWhenModelIdMissing() {
        assertThat(priceCache.cost(null, 100, 100)).isEqualByComparingTo("0");
        verify(modelMapper, times(0)).selectById(org.mockito.ArgumentMatchers.anyLong());
    }

    private AiModel model(String inputPrice, String outputPrice) {
        AiModel model = new AiModel();
        model.setModelId(1L);
        model.setInputPrice(inputPrice == null ? null : new BigDecimal(inputPrice));
        model.setOutputPrice(outputPrice == null ? null : new BigDecimal(outputPrice));
        return model;
    }

}
