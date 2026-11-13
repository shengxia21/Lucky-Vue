package com.lucky.ai.service.impl;

import com.lucky.ai.domain.AiModel;
import com.lucky.ai.domain.vo.AiModelTestVo;
import com.lucky.ai.mapper.AiModelMapper;
import com.lucky.ai.support.AiModelResolver;
import com.lucky.common.ai.gateway.AiGateway;
import com.lucky.common.ai.model.ChatResult;
import com.lucky.common.ai.model.EmbeddingResult;
import com.lucky.common.ai.model.ModelConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 模型连通性测试
 * <p>
 * 关键约束：向量模型必须走 /embeddings，对话模型必须走 /chat/completions。
 * 两者协议不同，混用会直接报「model_not_supported」。
 *
 * @author lucky
 */
@ExtendWith(MockitoExtension.class)
class AiChatServiceImplTest {

    @Mock
    private AiModelResolver modelResolver;
    @Mock
    private AiGateway aiGateway;
    @Mock
    private AiModelMapper modelMapper;

    @InjectMocks
    private AiChatServiceImpl chatService;

    private static ModelConfig config() {
        return new ModelConfig(1L, 2L, "openai", "https://api.example.com/v1", "sk-test", "text-embedding-3", null, null, null, false);
    }

    @Test
    @DisplayName("向量模型连通测试走 embedding 接口，并回带实际维度与配置维度")
    void testEmbeddingModel() {
        AiModel model = new AiModel();
        model.setModelId(1L);
        model.setModelType("embedding");
        model.setDimension(1024);
        when(modelMapper.selectById(1L)).thenReturn(model);
        when(modelResolver.buildConfig(1L)).thenReturn(config());
        when(aiGateway.embedding(any(), anyList(), anyInt(), any()))
            .thenReturn(new EmbeddingResult(List.of(new float[1536]), 12, 88L));

        AiModelTestVo vo = chatService.test(1L, "连通性测试");

        assertThat(vo.getVectorDimension()).isEqualTo(1536);
        assertThat(vo.getExpectedDimension()).isEqualTo(1024);
        assertThat(vo.getLatencyMs()).isEqualTo(88L);
        verify(aiGateway, never()).chat(any(), anyList(), any());
    }

    @Test
    @DisplayName("对话模型连通测试仍走 chat 接口，不触发向量化")
    void testChatModel() {
        AiModel model = new AiModel();
        model.setModelId(1L);
        model.setModelType("chat");
        when(modelMapper.selectById(1L)).thenReturn(model);
        when(modelResolver.buildConfig(1L)).thenReturn(config());
        when(aiGateway.chat(any(), anyList(), any()))
            .thenReturn(new ChatResult("你好", 5, 3, 120L, "STOP"));

        AiModelTestVo vo = chatService.test(1L, "你好");

        assertThat(vo.getContent()).isEqualTo("你好");
        assertThat(vo.getCompletionTokens()).isEqualTo(3);
        assertThat(vo.getVectorDimension()).isNull();
        verify(aiGateway, never()).embedding(any(), anyList(), anyInt(), any());
    }

}
