package com.lucky.common.rag.parse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 文本分片测试
 *
 * @author lucky
 */
class TextSplitterTest {

    private final TextSplitter splitter = new TextSplitter();

    @Test
    @DisplayName("空文本应返回空列表")
    void shouldReturnEmptyForBlankText() {
        assertThat(splitter.split("", 200, 40)).isEmpty();
        assertThat(splitter.split(null, 200, 40)).isEmpty();
        assertThat(splitter.split("   \n  ", 200, 40)).isEmpty();
    }

    @Test
    @DisplayName("短文本应作为单个分片返回")
    void shouldKeepShortTextAsSingleChunk() {
        List<String> chunks = splitter.split("这是一段很短的文本。", 200, 40);
        assertThat(chunks).hasSize(1);
        assertThat(chunks.get(0)).isEqualTo("这是一段很短的文本。");
    }

    @Test
    @DisplayName("长文本应按长度切分且不超过上限")
    void shouldSplitLongTextWithinLimit() {
        String text = "第一句话的内容。".repeat(100);
        List<String> chunks = splitter.split(text, 200, 40);

        assertThat(chunks).hasSizeGreaterThan(1);
        assertThat(chunks).allMatch(chunk -> chunk.length() <= 200);
    }

    @Test
    @DisplayName("相邻分片应保留重叠内容")
    void shouldKeepOverlapBetweenChunks() {
        // 无句子边界的定长数字串，保证切分点固定在字符位置
        String text = IntStream.range(0, 100)
            .mapToObj(i -> String.format("%03d", i))
            .collect(Collectors.joining());

        List<String> chunks = splitter.split(text, 150, 30);

        assertThat(chunks).hasSizeGreaterThan(1);
        String expectedOverlap = text.substring(120, 150);
        assertThat(chunks.get(1)).startsWith(expectedOverlap);
    }

    @Test
    @DisplayName("应在句子边界处断开，不把句子劈开")
    void shouldBreakAtSentenceBoundary() {
        String sentence = "这是一个完整的句子。";
        String text = sentence.repeat(40);
        List<String> chunks = splitter.split(text, 100, 20);

        assertThat(chunks).isNotEmpty();
        // 除最后一片外，每片都应以句号结尾
        for (int i = 0; i < chunks.size() - 1; i++) {
            assertThat(chunks.get(i)).endsWith("。");
        }
    }

}
