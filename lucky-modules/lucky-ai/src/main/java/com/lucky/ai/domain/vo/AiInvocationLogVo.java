package com.lucky.ai.domain.vo;

import io.github.linpeilie.annotations.AutoMapper;
import lombok.Data;
import com.lucky.ai.domain.AiInvocationLog;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 调用日志视图对象 ai_invocation_log
 *
 * @author lucky
 */
@Data
@AutoMapper(target = AiInvocationLog.class)
public class AiInvocationLogVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 日志ID
     */
    private Long logId;

    /**
     * 链路标识
     */
    private String traceId;

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 用户昵称，便于页面直接展示；系统调用或用户已删除时为空
     */
    private String userName;

    /**
     * 部门ID
     */
    private Long deptId;

    /**
     * 业务场景
     */
    private String scene;

    /**
     * 厂商ID
     */
    private Long providerId;

    /**
     * 模型ID
     */
    private Long modelId;

    /**
     * 模型标识
     */
    private String modelKey;

    /**
     * 输入Token
     */
    private Integer promptTokens;

    /**
     * 输出Token
     */
    private Integer completionTokens;

    /**
     * 总Token
     */
    private Integer totalTokens;

    /**
     * 成本（元）
     */
    private BigDecimal cost;

    /**
     * 耗时（毫秒）
     */
    private Long latencyMs;

    /**
     * 状态（0成功 1失败）
     */
    private String status;

    /**
     * 失败原因
     */
    private String errorMsg;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

}
