package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiEvalRunBo;
import com.lucky.ai.domain.vo.AiEvalResultVo;
import com.lucky.ai.domain.vo.AiEvalRunVo;
import com.lucky.ai.service.IAiEvalResultService;
import com.lucky.ai.service.IAiEvalRunService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.domain.R;
import com.lucky.common.log.annotation.Log;
import com.lucky.common.log.enums.BusinessType;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.redis.annotation.RepeatSubmit;
import com.lucky.common.web.core.BaseController;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * AI 评测运行
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/eval/run")
public class AiEvalRunController extends BaseController {

    private final IAiEvalRunService runService;
    private final IAiEvalResultService resultService;

    /**
     * 分页查询运行批次列表
     */
    @SaCheckPermission("ai:eval:list")
    @GetMapping("/list")
    public R<PageResult<AiEvalRunVo>> list(AiEvalRunBo bo, PageQuery pageQuery) {
        return R.ok(runService.queryPage(bo, pageQuery));
    }

    /**
     * 触发评测，返回批次ID，实际执行在后台线程
     */
    @SaCheckPermission("ai:eval:run")
    @Log(title = "AI评测", businessType = BusinessType.OTHER)
    @RepeatSubmit(interval = 3000, message = "评测已提交，请勿重复操作")
    @PostMapping("/trigger/{datasetId}")
    public R<Long> trigger(@PathVariable Long datasetId) {
        return R.ok(runService.trigger(datasetId));
    }

    /**
     * 取消运行中的批次
     * <p>
     * 不中断线程：执行线程会在当前用例跑完后停止，已完成用例的明细保留。
     */
    @SaCheckPermission("ai:eval:cancel")
    @Log(title = "AI评测", businessType = BusinessType.UPDATE)
    @RepeatSubmit(interval = 3000, message = "取消请求已提交，请勿重复操作")
    @PostMapping("/cancel/{runId}")
    public R<Void> cancel(@PathVariable Long runId) {
        return toAjax(runService.cancel(runId));
    }

    /**
     * 查询某个批次的明细结果
     */
    @SaCheckPermission("ai:eval:list")
    @GetMapping("/result/list")
    public R<PageResult<AiEvalResultVo>> results(@RequestParam Long runId, PageQuery pageQuery) {
        return R.ok(resultService.queryPage(runId, pageQuery));
    }

}
