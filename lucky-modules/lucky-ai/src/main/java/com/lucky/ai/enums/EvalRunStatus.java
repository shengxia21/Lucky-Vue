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
     * 已取消
     * <p>
     * 用户主动终止或执行上下文丢失（如进程重启）后回收的批次。
     * 与失败区分开：失败是「跑完了但出错」，取消是「没跑完」，
     * 且已完成用例的统计仍然有效。
     */
    CANCELLED("cancelled", "已取消"),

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
