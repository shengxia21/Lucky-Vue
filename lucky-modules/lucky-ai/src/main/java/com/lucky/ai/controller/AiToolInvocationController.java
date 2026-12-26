package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiToolInvocationBo;
import com.lucky.ai.domain.vo.AiToolInvocationVo;
import com.lucky.ai.service.IAiToolInvocationService;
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
 * AI 工具调用审批
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/approval")
public class AiToolInvocationController extends BaseController {

    private final IAiToolInvocationService invocationService;

    /**
     * 分页查询审批单
     */
    @SaCheckPermission("ai:approval:list")
    @GetMapping("/list")
    public R<PageResult<AiToolInvocationVo>> list(AiToolInvocationBo bo, PageQuery pageQuery) {
        return R.ok(invocationService.queryPage(bo, pageQuery));
    }

    /**
     * 审批通过并执行
     */
    @SaCheckPermission("ai:approval:approve")
    @Log(title = "AI工具审批", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PostMapping("/{invocationId}/approve")
    public R<Void> approve(@PathVariable Long invocationId,
                           @RequestParam(required = false) String remark) {
        return toAjax(invocationService.approve(invocationId, remark));
    }

    /**
     * 审批拒绝
     */
    @SaCheckPermission("ai:approval:approve")
    @Log(title = "AI工具审批", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PostMapping("/{invocationId}/reject")
    public R<Void> reject(@PathVariable Long invocationId,
                          @RequestParam(required = false) String remark) {
        return toAjax(invocationService.reject(invocationId, remark));
    }

}
