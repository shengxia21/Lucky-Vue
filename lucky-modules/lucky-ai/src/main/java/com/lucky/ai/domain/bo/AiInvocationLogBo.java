package com.lucky.ai.domain.bo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 调用日志查询对象
 * <p>
 * 审计场景按「人、场景、模型、结果、时间」组合筛选，
 * 时间范围用闭区间，便于把某次故障的时间窗整段捞出来。
 *
 * @author lucky
 */
@Data
public class AiInvocationLogBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 部门ID
     */
    private Long deptId;

    /**
     * 业务场景
     */
    private String scene;

    /**
     * 模型ID
     */
    private Long modelId;

    /**
     * 状态（0成功 1失败）
     */
    private String status;

    /**
     * 链路标识
     */
    private String traceId;

    /**
     * 开始时间
     */
    private LocalDateTime beginTime;

    /**
     * 结束时间
     */
    private LocalDateTime endTime;

}
