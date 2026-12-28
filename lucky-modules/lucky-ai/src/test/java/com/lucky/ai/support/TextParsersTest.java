package com.lucky.ai.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 逗号分隔文本解析
 *
 * @author lucky
 */
class TextParsersTest {

    @Test
    @DisplayName("解析数字ID列表：忽略空白项与非法数字，不因单个脏值失败")
    void parsesLongListSkipsInvalidItems() {
        assertThat(TextParsers.parseLongList("1, 2,,abc, 3 ")).containsExactly(1L, 2L, 3L);
        assertThat(TextParsers.parseLongList("")).isEmpty();
        assertThat(TextParsers.parseLongList(null)).isEmpty();
    }

    @Test
    @DisplayName("拆分逗号文本：去空白并丢弃空片段")
    void splitsCsvTrimmedAndNonEmpty() {
        assertThat(TextParsers.splitCsv(" 退款, 流程 ,", ",")).containsExactly("退款", "流程");
        assertThat(TextParsers.splitCsv("  ", ",")).isEmpty();
    }

}
