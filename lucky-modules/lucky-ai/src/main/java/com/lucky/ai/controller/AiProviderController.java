package com.lucky.ai.controller;

import jakarta.validation.constraints.NotNull;
import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiProviderBo;
import com.lucky.ai.domain.vo.AiProviderVo;
import com.lucky.ai.service.IAiProviderService;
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
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * AI 厂商管理
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/provider")
public class AiProviderController extends BaseController {

    private final IAiProviderService providerService;

    /**
     * 分页查询厂商列表
     */
    @SaCheckPermission("ai:provider:list")
    @GetMapping("/list")
    public R<PageResult<AiProviderVo>> list(AiProviderBo bo, PageQuery pageQuery) {
        return R.ok(providerService.queryPage(bo, pageQuery));
    }

    /**
     * 查询全部启用厂商，用于下拉选择
     */
    @SaCheckPermission("ai:provider:list")
    @GetMapping("/option")
    public R<List<AiProviderVo>> option() {
        return R.ok(providerService.queryList());
    }

    /**
     * 获取厂商详情
     */
    @SaCheckPermission("ai:provider:query")
    @GetMapping("/{providerId}")
    public R<AiProviderVo> getInfo(@NotNull(message = "主键不能为空") @PathVariable Long providerId) {
        return R.ok(providerService.queryById(providerId));
    }

    /**
     * 新增厂商
     */
    @SaCheckPermission("ai:provider:add")
    @Log(title = "AI厂商", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Validated(AddGroup.class) @RequestBody AiProviderBo bo) {
        return toAjax(providerService.insert(bo));
    }

    /**
     * 修改厂商
     */
    @SaCheckPermission("ai:provider:edit")
    @Log(title = "AI厂商", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody AiProviderBo bo) {
        return toAjax(providerService.update(bo));
    }

    /**
     * 删除厂商
     */
    @SaCheckPermission("ai:provider:remove")
    @Log(title = "AI厂商", businessType = BusinessType.DELETE)
    @DeleteMapping("/{providerIds}")
    public R<Void> remove(@NotEmpty(message = "主键不能为空") @PathVariable Long[] providerIds) {
        return toAjax(providerService.deleteByIds(providerIds));
    }

}
