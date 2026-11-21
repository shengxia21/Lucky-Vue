package com.lucky.ai.enums;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 评测批次状态
 * <p>
 * 与字典 {@code ai_eval_run_status} 对应。评测是异步执行的，
 * 页面需要靠这个状态轮询进度，因此运行中的批次不能被重复触发。
 *
 * @author lucky
 */
@Getter
@AllArgsConstructor
public enum EvalRunStatus {

    /**
     * 运行中
     */
    RUNNING("running", "运行中"),

    /**
     * 已完成
     */
    FINISHED("finished", "已完成"),

    /**
     * 执行失败
     */
    FAILED("failed", "执行失败");

    private final String code;

    private final String label;

    public static EvalRunStatus ofNullable(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        for (EvalRunStatus status : values()) {
            if (status.code.equals(code)) {
                return status;
            }
        }
        return null;
    }

    public boolean is(String code) {
        return this.code.equals(code);
    }

}
