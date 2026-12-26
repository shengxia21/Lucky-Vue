package com.lucky.ai.eval;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import com.lucky.ai.constant.EvalLimits;
import com.lucky.ai.domain.AiEvalCase;
import com.lucky.common.core.utils.StringUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 评测评分器
 * <p>
 * 判定规则刻意做得简单可解释，不用大模型当裁判——评审人需要能一眼看出「为什么这条没过」，
 * 而不是再信一次模型。三个维度：
 * <p>
 * 1. 禁止词：命中任一直接不通过，用于验证模型没有胡说或越界；
 * 2. 期望关键词：全部命中才算该维度通过，用于验证回答覆盖了关键事实；
 * 3. 期望文档：引用里出现任一期望文档即通过，用于验证 RAG 召回是否正确。
 * <p>
 * 没有配置任何维度的用例，退化为「回答非空且不含禁止词」即通过。
 *
 * @author lucky
 */
@Slf4j
@ConditionalOnAiEnabled
@Component
public class EvalScorer {

    private static final BigDecimal FULL_SCORE = BigDecimal.valueOf(100);

    /**
     * 评分
     *
     * @param evalCase 用例
     * @param answer   被测目标的回答
     */
    public EvalScore score(AiEvalCase evalCase, EvalAnswer answer) {
        if (answer.error() != null) {
            return new EvalScore(false, BigDecimal.ZERO, List.of(), List.of(), List.of(), List.of());
        }
        String text = normalize(answer.answer());
        List<String> expectKeywords = split(evalCase.getExpectKeywords());
        List<String> forbidKeywords = split(evalCase.getForbidKeywords());
        List<String> expectDocIds = split(evalCase.getExpectDocIds());

        // 禁止词命中直接判失败，不参与打分
        List<String> forbidHits = forbidKeywords.stream().filter(word -> text.contains(word.toLowerCase(Locale.ROOT))).toList();
        if (!forbidHits.isEmpty()) {
            return new EvalScore(false, BigDecimal.ZERO,
                List.of(), expectKeywords, forbidHits, List.of());
        }

        int dimensions = 0;
        int passedDimensions = 0;

        List<String> hitKeywords = new ArrayList<>();
        List<String> missKeywords = new ArrayList<>();
        if (!expectKeywords.isEmpty()) {
            dimensions++;
            for (String keyword : expectKeywords) {
                if (text.contains(keyword.toLowerCase(Locale.ROOT))) {
                    hitKeywords.add(keyword);
                } else {
                    missKeywords.add(keyword);
                }
            }
            if (missKeywords.isEmpty()) {
                passedDimensions++;
            }
        }

        List<String> hitDocIds = List.of();
        if (!expectDocIds.isEmpty()) {
            dimensions++;
            List<String> answerDocs = answer.docIds() == null ? List.of() : answer.docIds();
            hitDocIds = expectDocIds.stream().filter(answerDocs::contains).toList();
            if (!hitDocIds.isEmpty()) {
                passedDimensions++;
            }
        }

        // 未配置任何判定维度时，按「有回答且无禁止词」放行
        if (dimensions == 0) {
            boolean ok = StringUtils.isNotBlank(answer.answer());
            return new EvalScore(ok, ok ? FULL_SCORE : BigDecimal.ZERO,
                List.of(), List.of(), List.of(), List.of());
        }

        boolean passed = passedDimensions == dimensions;
        BigDecimal score = FULL_SCORE
            .multiply(BigDecimal.valueOf(passedDimensions))
            .divide(BigDecimal.valueOf(dimensions), 2, RoundingMode.HALF_UP);
        return new EvalScore(passed, score, hitKeywords, missKeywords, forbidHits, hitDocIds);
    }

    /**
     * 拆分逗号分隔的关键词，统一小写以便大小写不敏感匹配
     */
    private List<String> split(String value) {
        if (StringUtils.isBlank(value)) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String item : value.split(EvalLimits.KEYWORD_SEPARATOR)) {
            String trimmed = item.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return result;
    }

    private String normalize(String answer) {
        return answer == null ? "" : answer.toLowerCase(Locale.ROOT);
    }

}
