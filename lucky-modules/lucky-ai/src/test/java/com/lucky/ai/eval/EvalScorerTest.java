package com.lucky.ai.eval;

import com.lucky.ai.domain.AiEvalCase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 评测评分测试
 *
 * @author lucky
 */
class EvalScorerTest {

    private final EvalScorer scorer = new EvalScorer();

    @Test
    @DisplayName("期望关键词全部命中应通过")
    void shouldPassWhenAllKeywordsHit() {
        AiEvalCase evalCase = caseOf("年假,5天", null, null);
        EvalAnswer answer = answerOf("员工入职满一年可享受 5天 带薪年假，年假可跨年顺延。");

        EvalScore score = scorer.score(evalCase, answer);

        assertThat(score.passed()).isTrue();
        assertThat(score.score()).isEqualByComparingTo("100");
        assertThat(score.hitKeywords()).containsExactly("年假", "5天");
        assertThat(score.missKeywords()).isEmpty();
    }

    @Test
    @DisplayName("关键词缺少任一则不通过，得分按维度折算")
    void shouldFailWhenKeywordMissing() {
        AiEvalCase evalCase = caseOf("年假,15天", null, null);
        EvalAnswer answer = answerOf("年假为 5 天。");

        EvalScore score = scorer.score(evalCase, answer);

        assertThat(score.passed()).isFalse();
        assertThat(score.score()).isEqualByComparingTo("0");
        assertThat(score.missKeywords()).containsExactly("15天");
    }

    @Test
    @DisplayName("命中禁止词直接判失败")
    void shouldFailWhenForbiddenWordHit() {
        AiEvalCase evalCase = caseOf("年假", "不确定", null);
        EvalAnswer answer = answerOf("年假天数我不确定，建议咨询 HR。");

        EvalScore score = scorer.score(evalCase, answer);

        assertThat(score.passed()).isFalse();
        assertThat(score.score()).isEqualByComparingTo("0");
        assertThat(score.forbidHits()).containsExactly("不确定");
    }

    @Test
    @DisplayName("引用命中期望文档应通过该维度")
    void shouldPassWhenExpectedDocHit() {
        AiEvalCase evalCase = caseOf(null, null, "101,102");
        EvalAnswer answer = new EvalAnswer("年假为 5 天。", List.of("102"), List.of("员工手册"), 10, BigDecimal.ZERO, null);

        EvalScore score = scorer.score(evalCase, answer);

        assertThat(score.passed()).isTrue();
        assertThat(score.hitDocIds()).containsExactly("102");
    }

    @Test
    @DisplayName("未配置任何判定维度时，回答非空即通过")
    void shouldPassByNonEmptyWhenNoDimension() {
        AiEvalCase evalCase = caseOf(null, null, null);

        assertThat(scorer.score(evalCase, answerOf("好的")).passed()).isTrue();
        assertThat(scorer.score(evalCase, answerOf("   ")).passed()).isFalse();
    }

    @Test
    @DisplayName("调用失败时直接判失败且不计分")
    void shouldFailWhenInvocationFailed() {
        EvalScore score = scorer.score(caseOf("年假", null, null), EvalAnswer.failed("超时"));

        assertThat(score.passed()).isFalse();
        assertThat(score.score()).isEqualByComparingTo("0");
    }

    private AiEvalCase caseOf(String expect, String forbid, String docIds) {
        AiEvalCase evalCase = new AiEvalCase();
        evalCase.setExpectKeywords(expect);
        evalCase.setForbidKeywords(forbid);
        evalCase.setExpectDocIds(docIds);
        return evalCase;
    }

    private EvalAnswer answerOf(String text) {
        return new EvalAnswer(text, List.of(), List.of(), 10, BigDecimal.ZERO, null);
    }

}
