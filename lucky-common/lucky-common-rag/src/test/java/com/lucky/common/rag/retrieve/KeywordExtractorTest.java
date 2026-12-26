package com.lucky.common.rag.retrieve;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 检索关键词抽取
 * <p>
 * 关键词召回依赖精确子串匹配，若直接把整句自然语言传下去，长问句几乎匹配不到任何分片。
 * 这里锁住三类高价值信号：编号/数字、英文专有名词、切分后的中文词与二元组。
 *
 * @author lucky
 */
class KeywordExtractorTest {

    @Test
    @DisplayName("含编号的中文问句：抽出编号与中文关键词，而不是整句")
    void extractsCodeAndChineseKeywords() {
        List<String> keywords = KeywordExtractor.extract("订单 A1001 的退款流程是什么？");

        assertThat(keywords).contains("a1001", "订单", "退款", "流程");
        assertThat(keywords).doesNotContain("的", "什么", "是什么", "订单 a1001 的退款流程是什么？");
    }

    @Test
    @DisplayName("英文专有名词与问句虚词：保留专有名词，丢弃疑问词与停用词")
    void extractsProperNounsAndDropsStopWords() {
        List<String> keywords = KeywordExtractor.extract("如何配置 pgvector 的 HNSW 索引？");

        assertThat(keywords).contains("pgvector", "hnsw", "配置", "索引");
        assertThat(keywords).doesNotContain("如何", "的", "什么");
    }

    @Test
    @DisplayName("英文问句：保留编号与实义词，过滤英文停用词并统一小写")
    void extractsAsciiTokenAndFiltersEnglishStopWords() {
        List<String> keywords = KeywordExtractor.extract("What is ORD-2024-001 status?");

        assertThat(keywords).containsExactly("ord-2024-001", "status");
    }

    @Test
    @DisplayName("全角编号会归一化为半角，查询与文档按同一口径匹配")
    void normalizesFullWidthTokens() {
        List<String> keywords = KeywordExtractor.extract("查询订单Ａ１００１");

        assertThat(keywords).contains("a1001");
    }

    @Test
    @DisplayName("空查询或纯标点：返回空列表，由调用方跳过关键词召回")
    void returnsEmptyWhenNoKeyword() {
        assertThat(KeywordExtractor.extract(null)).isEmpty();
        assertThat(KeywordExtractor.extract("   ")).isEmpty();
        assertThat(KeywordExtractor.extract("？？！！……")).isEmpty();
        assertThat(KeywordExtractor.extract("的了是什么")).isEmpty();
    }

    @Test
    @DisplayName("关键词去重且数量有上限，避免长问句拼出过大的 OR 条件")
    void deduplicatesAndCapsKeywords() {
        List<String> keywords = KeywordExtractor.extract(
            "订单订单订单 A1001 A1001 请详细说明企业知识库检索增强生成系统的配置流程与常见问题处理方式以及注意事项");

        assertThat(keywords).doesNotHaveDuplicates();
        assertThat(keywords).hasSizeLessThanOrEqualTo(10);
        assertThat(keywords).contains("a1001", "订单");
    }

}
