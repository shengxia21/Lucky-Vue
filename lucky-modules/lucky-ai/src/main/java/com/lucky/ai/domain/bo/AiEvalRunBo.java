package com.lucky.ai.domain.bo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 评测运行批次查询对象 ai_eval_run
 * <p>
 * 批次由系统在触发评测时生成，不提供新增与修改入口，因此这里只保留查询字段。
 *
 * @author lucky
 */
@Data
public class AiEvalRunBo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 数据集ID，为空时查询全部数据集
     */
    private Long datasetId;

    /**
     * 批次状态（running/finished/failed），与字典 ai_eval_run_status 对应
     */
    private String status;

}
