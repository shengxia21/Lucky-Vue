package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiModelRouteBo;
import com.lucky.ai.domain.vo.AiModelRouteVo;
import com.lucky.ai.service.IAiModelRouteService;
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

import java.util.List;

/**
 * AI 模型路由管理
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/route")
public class AiModelRouteController extends BaseController {

    private final IAiModelRouteService routeService;

    /**
     * 分页查询路由列表
     */
    @SaCheckPermission("ai:route:list")
    @GetMapping("/list")
    public R<PageResult<AiModelRouteVo>> list(AiModelRouteBo bo, PageQuery pageQuery) {
        return R.ok(routeService.queryPage(bo, pageQuery));
    }

    /**
     * 查询全部启用路由
     */
    @SaCheckPermission("ai:route:list")
    @GetMapping("/option")
    public R<List<AiModelRouteVo>> option() {
        return R.ok(routeService.queryList());
    }

    /**
     * 新增路由
     */
    @SaCheckPermission("ai:route:add")
    @Log(title = "AI路由", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Validated(AddGroup.class) @RequestBody AiModelRouteBo bo) {
        return toAjax(routeService.insert(bo));
    }

    /**
     * 修改路由
     */
    @SaCheckPermission("ai:route:edit")
    @Log(title = "AI路由", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody AiModelRouteBo bo) {
        return toAjax(routeService.update(bo));
    }

    /**
     * 删除路由
     */
    @SaCheckPermission("ai:route:remove")
    @Log(title = "AI路由", businessType = BusinessType.DELETE)
    @DeleteMapping("/{routeIds}")
    public R<Void> remove(@NotEmpty(message = "主键不能为空") @PathVariable Long[] routeIds) {
        return toAjax(routeService.deleteByIds(routeIds));
    }

}
