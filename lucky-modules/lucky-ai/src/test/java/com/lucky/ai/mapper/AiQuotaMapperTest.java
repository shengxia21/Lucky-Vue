package com.lucky.ai.mapper;

import com.lucky.ai.enums.QuotaSubjectType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 配额 Mapper 上的 SQL 常量
 * <p>
 * 数据权限注解要求编译期常量，Mapper 里只能写字面量，这里锁住它与枚举码的一致性，
 * 避免枚举改码后 SQL 条件悄悄失配。
 *
 * @author lucky
 */
class AiQuotaMapperTest {

    @Test
    @DisplayName("主体类型 SQL 常量与配额主体枚举码保持一致")
    void subjectTypeConstantsMatchEnumCodes() {
        assertThat(AiQuotaMapper.SUBJECT_TYPE_DEPT).isEqualTo(QuotaSubjectType.DEPT.getCode());
        assertThat(AiQuotaMapper.SUBJECT_TYPE_USER).isEqualTo(QuotaSubjectType.USER.getCode());
        assertThat(AiQuotaMapper.DEPT_SUBJECT_SCOPE)
            .contains("subject_type = '" + QuotaSubjectType.DEPT.getCode() + "'")
            .contains("subject_type = '" + QuotaSubjectType.USER.getCode() + "'");
        assertThat(AiQuotaMapper.USER_SUBJECT_SCOPE)
            .contains("subject_type = '" + QuotaSubjectType.USER.getCode() + "'");
    }

}
