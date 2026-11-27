package com.lucky.ai.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiResourceGrantBo;
import com.lucky.ai.domain.vo.AiResourceGrantVo;
import com.lucky.ai.service.IAiResourceGrantService;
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
     * 覆盖式保存角色授权，传空数组表示清空
     */
    @SaCheckPermission("ai:grant:add")
    @Log(title = "AI资源授权", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PostMapping("/role")
    public R<Void> saveRoleGrants(@RequestParam String resourceType,
                                  @RequestParam Long resourceId,
                                  @RequestBody List<Long> roleIds) {
        return toAjax(grantService.saveRoleGrants(resourceType, resourceId, roleIds));
    }

    /**
     * 删除授权
     */
    @SaCheckPermission("ai:grant:remove")
    @Log(title = "AI资源授权", businessType = BusinessType.DELETE)
    @DeleteMapping("/{grantIds}")
    public R<Void> remove(@PathVariable Long[] grantIds) {
        return toAjax(grantService.deleteByIds(grantIds));
    }

}
