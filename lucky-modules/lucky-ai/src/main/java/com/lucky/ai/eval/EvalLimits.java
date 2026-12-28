package com.lucky.ai.eval;

import com.lucky.ai.support.AuditFields;

/**
 * 评测相关限制
 * <p>
 * 评测会批量落库，字段长度必须有上限，否则一条超长回答就能让整个批次失败。
 *
 * @author lucky
 */
public final class EvalLimits {

    /**
     * 关键词分隔符，与前端输入约定一致
     */
    public static final String KEYWORD_SEPARATOR = ",";

    /**
     * 回答入库的最大长度
     */
    public static final int ANSWER_MAX_LENGTH = 4000;

    /**
     * 引用摘要入库的最大长度
     */
    public static final int REFERENCES_MAX_LENGTH = 2000;

    /**
     * 关键词类字段入库的最大长度
     */
    public static final int KEYWORD_FIELD_MAX_LENGTH = 500;

    /**
     * 期望关键词快照的最大长度，与用例表字段保持一致
     */
    public static final int EXPECT_KEYWORD_MAX_LENGTH = 1000;

    /**
     * 期望文档名称快照的最大长度
     */
    public static final int EXPECT_DOC_NAMES_MAX_LENGTH = 1000;

    /**
     * 错误信息入库的最大长度
     */
    public static final int ERROR_MAX_LENGTH = AuditFields.ERROR_MSG_MAX_LENGTH;

    /**
     * 智能体单条用例的超时时间（秒）
     * <p>
     * 智能体接口是流式的，评测需要同步等完整答案，必须设上限，
     * 否则一条卡住的用例会让整个批次一直挂着。
     */
    public static final long AGENT_TIMEOUT_SECONDS = 120;

    private EvalLimits() {
    }

}
