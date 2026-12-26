package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiResourceGrantBo;
import com.lucky.ai.domain.bo.AiResourceGrantItemBo;
import com.lucky.ai.domain.bo.AiResourceGrantSaveBo;
import com.lucky.ai.domain.vo.AiResourceGrantExcludedVo;
import com.lucky.ai.domain.vo.AiResourceGrantItemVo;
import com.lucky.ai.domain.vo.AiResourceGrantVo;
import com.lucky.ai.service.IAiResourceGrantService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.domain.R;
import com.lucky.common.log.annotation.Log;
import com.lucky.common.log.enums.BusinessType;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.redis.annotation.RepeatSubmit;
import com.lucky.common.web.core.BaseController;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * AI 资源授权
 * <p>
 * 维护模型 / 智能体 / 知识库的使用范围。未配置授权的资源不限制，
 * 一旦配置则只对授权的角色或用户开放。
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/grant")
public class AiResourceGrantController extends BaseController {

    private final IAiResourceGrantService grantService;

    /**
     * 分页查询授权列表
     */
    @SaCheckPermission("ai:grant:list")
    @GetMapping("/list")
    public R<PageResult<AiResourceGrantVo>> list(AiResourceGrantBo bo, PageQuery pageQuery) {
        return R.ok(grantService.queryPage(bo, pageQuery));
    }

    /**
     * 查询某个资源已配置的授权
     */
    @SaCheckPermission("ai:grant:list")
    @GetMapping("/resource")
    public R<List<AiResourceGrantVo>> resource(@RequestParam String resourceType,
                                               @RequestParam Long resourceId) {
        return R.ok(grantService.queryByResource(resourceType, resourceId));
    }

    /**
     * 分页查询某类型的资源及其授权情况
     * <p>
     * 资源授权页主列表：一行一个资源，直接带上已授权的角色与用户，
     * 不需要先选中资源才知道分配给了谁。
     */
    @SaCheckPermission("ai:grant:list")
    @GetMapping("/resources")
    public R<PageResult<AiResourceGrantItemVo>> resources(AiResourceGrantItemBo bo) {
        return R.ok(grantService.queryResourcePage(bo));
    }

    /**
     * 覆盖式保存资源授权
     * <p>
     * 角色与用户一次提交：本次未提交的对象会被清空，全部为空表示恢复为不限制。
     */
    @SaCheckPermission("ai:grant:add")
    @Log(title = "AI资源授权", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PostMapping("/save")
    public R<Void> saveGrants(@Valid @RequestBody AiResourceGrantSaveBo bo) {
        return toAjax(grantService.saveGrants(bo));
    }

    /**
     * 查询不需要、也不允许被授权的对象
     * <p>
     * 超级管理员及其角色默认拥有全部资源的使用权限，
     * 授权页的角色、用户下拉都不应再把它们列为可选项。
     */
    @SaCheckPermission("ai:grant:list")
    @GetMapping("/excluded-subjects")
    public R<AiResourceGrantExcludedVo> excludedSubjects() {
        return R.ok(grantService.queryExcludedSubjects());
    }

    /**
     * 删除授权
     */
    @SaCheckPermission("ai:grant:remove")
    @Log(title = "AI资源授权", businessType = BusinessType.DELETE)
    @DeleteMapping("/{grantIds}")
    public R<Void> remove(@NotEmpty(message = "主键不能为空") @PathVariable Long[] grantIds) {
        return toAjax(grantService.deleteByIds(grantIds));
    }

}
