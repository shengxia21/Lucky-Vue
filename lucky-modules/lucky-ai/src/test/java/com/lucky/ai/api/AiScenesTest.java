package com.lucky.ai.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 评测流量场景标记
 *
 * @author lucky
 */
class AiScenesTest {

    @Test
    @DisplayName("评测场景带 eval: 前缀，路由场景可还原，重复标记保持幂等")
    void marksAndStripsEvalScene() {
        String eval = AiScenes.evalScene(AiScenes.RAG);
        assertThat(eval).isEqualTo("eval:rag");
        assertThat(AiScenes.isEval(eval)).isTrue();
        assertThat(AiScenes.routeScene(eval)).isEqualTo("rag");
        assertThat(AiScenes.evalScene(eval)).isEqualTo("eval:rag");

        assertThat(AiScenes.isEval(AiScenes.CHAT)).isFalse();
        assertThat(AiScenes.routeScene(AiScenes.CHAT)).isEqualTo("chat");
        assertThat(AiScenes.routeScene(null)).isNull();
        assertThat(AiScenes.isEval(null)).isFalse();
    }

}
