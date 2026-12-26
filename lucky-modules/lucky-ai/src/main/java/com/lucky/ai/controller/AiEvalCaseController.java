package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiEvalCaseBo;
import com.lucky.ai.domain.vo.AiEvalCaseVo;
import com.lucky.ai.service.IAiEvalCaseService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.domain.R;
import com.lucky.common.core.validate.AddGroup;
import com.lucky.common.core.validate.EditGroup;
import com.lucky.common.log.annotation.Log;
import com.lucky.common.log.enums.BusinessType;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.redis.annotation.RepeatSubmit;
import com.lucky.common.web.core.BaseController;
import jakarta.validation.constraints.NotEmpty;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/**
 * AI 评测用例
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/eval/case")
public class AiEvalCaseController extends BaseController {

    private final IAiEvalCaseService caseService;

    /**
     * 分页查询用例列表，按数据集过滤
     */
    @SaCheckPermission("ai:eval:list")
    @GetMapping("/list")
    public R<PageResult<AiEvalCaseVo>> list(AiEvalCaseBo bo, PageQuery pageQuery) {
        return R.ok(caseService.queryPage(bo, pageQuery));
    }

    /**
     * 新增用例
     */
    @SaCheckPermission("ai:eval:edit")
    @Log(title = "AI评测用例", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Validated(AddGroup.class) @RequestBody AiEvalCaseBo bo) {
        return toAjax(caseService.insert(bo));
    }

    /**
     * 修改用例，只影响后续批次，历史结果保留快照
     */
    @SaCheckPermission("ai:eval:edit")
    @Log(title = "AI评测用例", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody AiEvalCaseBo bo) {
        return toAjax(caseService.update(bo));
    }

    /**
     * 批量删除用例
     */
    @SaCheckPermission("ai:eval:edit")
    @Log(title = "AI评测用例", businessType = BusinessType.DELETE)
    @DeleteMapping("/{caseIds}")
    public R<Void> remove(@NotEmpty(message = "主键不能为空") @PathVariable Long[] caseIds) {
        return toAjax(caseService.deleteByIds(caseIds));
    }

}
