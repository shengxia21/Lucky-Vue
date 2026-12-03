package com.lucky.ai.domain;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * AI 调用日志表 ai_invocation_log
 * <p>
 * 追加型数据，不做更新，因此不继承 BaseEntity。
 *
 * @author lucky
 */
@Data
@TableName("ai_invocation_log")
public class AiInvocationLog implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 日志ID
     */
    @TableId(value = "log_id")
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
     * 成本（元），按模型单价与本次 Token 计算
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
