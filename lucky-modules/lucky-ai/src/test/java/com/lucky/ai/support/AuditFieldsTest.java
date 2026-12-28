package com.lucky.ai.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 审计文本截断
 *
 * @author lucky
 */
class AuditFieldsTest {

    @Test
    @DisplayName("按上限截断并追加后缀，未超限与空值原样返回")
    void truncatesWithSuffix() {
        assertThat(AuditFields.truncate("abcdef", 3, "...")).isEqualTo("abc...");
        assertThat(AuditFields.truncate("abc", 3, "...")).isEqualTo("abc");
        assertThat(AuditFields.truncate(null, 3, "...")).isNull();
    }

    @Test
    @DisplayName("按列宽截断时总长度不超过列宽")
    void truncatesToColumnLength() {
        String result = AuditFields.truncateToColumn("x".repeat(20), 10);

        assertThat(result).hasSize(10).endsWith("...");
        assertThat(AuditFields.truncateToColumn("short", 10)).isEqualTo("short");
    }

}
