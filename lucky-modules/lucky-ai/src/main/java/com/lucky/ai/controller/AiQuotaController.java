package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiQuotaBo;
import com.lucky.ai.domain.vo.AiQuotaVo;
import com.lucky.ai.service.IAiQuotaService;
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
 * AI 配额与用量
 * <p>
 * 维护用户 / 部门 / 全局三层的 Token 与费用额度，并提供手动重置入口。
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/quota")
public class AiQuotaController extends BaseController {

    private final IAiQuotaService quotaService;

    /**
     * 分页查询配额列表
     */
    @SaCheckPermission("ai:quota:list")
    @GetMapping("/list")
    public R<PageResult<AiQuotaVo>> list(AiQuotaBo bo, PageQuery pageQuery) {
        return R.ok(quotaService.queryPage(bo, pageQuery));
    }

    /**
     * 新增配额
     */
    @SaCheckPermission("ai:quota:add")
    @Log(title = "AI配额", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Validated(AddGroup.class) @RequestBody AiQuotaBo bo) {
        return toAjax(quotaService.insert(bo));
    }

    /**
     * 修改配额
     */
    @SaCheckPermission("ai:quota:edit")
    @Log(title = "AI配额", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody AiQuotaBo bo) {
        return toAjax(quotaService.update(bo));
    }

    /**
     * 删除配额
     */
    @SaCheckPermission("ai:quota:remove")
    @Log(title = "AI配额", businessType = BusinessType.DELETE)
    @DeleteMapping("/{quotaIds}")
    public R<Void> remove(@NotEmpty(message = "主键不能为空") @PathVariable Long[] quotaIds) {
        return toAjax(quotaService.deleteByIds(quotaIds));
    }

    /**
     * 手动重置已用量，用于临时放开额度
     */
    @SaCheckPermission("ai:quota:reset")
    @Log(title = "AI配额", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PostMapping("/{quotaId}/reset")
    public R<Void> reset(@PathVariable Long quotaId) {
        return toAjax(quotaService.reset(quotaId));
    }

}
