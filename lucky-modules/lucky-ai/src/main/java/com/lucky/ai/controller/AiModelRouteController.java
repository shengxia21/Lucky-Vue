package com.lucky.ai.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiModelRouteBo;
import com.lucky.ai.domain.vo.AiModelRouteVo;
import com.lucky.ai.service.IAiModelConfigService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.domain.R;
import com.lucky.common.log.annotation.Log;
import com.lucky.common.log.enums.BusinessType;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.redis.annotation.RepeatSubmit;
import com.lucky.common.web.core.BaseController;
import jakarta.validation.Valid;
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
@RestController
@RequestMapping("/ai/route")
public class AiModelRouteController extends BaseController {

    private final IAiModelConfigService configService;

    /**
     * 分页查询路由列表
     */
    @SaCheckPermission("ai:route:list")
    @GetMapping("/list")
    public R<PageResult<AiModelRouteVo>> list(AiModelRouteBo bo, PageQuery pageQuery) {
        return R.ok(configService.queryRoutePage(bo, pageQuery));
    }

    /**
     * 查询全部启用路由
     */
    @SaCheckPermission("ai:route:list")
    @GetMapping("/option")
    public R<List<AiModelRouteVo>> option() {
        return R.ok(configService.queryRouteList());
    }

    /**
     * 新增路由
     */
    @SaCheckPermission("ai:route:add")
    @Log(title = "AI路由", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Valid @RequestBody AiModelRouteBo bo) {
        return toAjax(configService.insertRoute(bo));
    }

    /**
     * 修改路由
     */
    @SaCheckPermission("ai:route:edit")
    @Log(title = "AI路由", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Valid @RequestBody AiModelRouteBo bo) {
        return toAjax(configService.updateRoute(bo));
    }

    /**
     * 删除路由
     */
    @SaCheckPermission("ai:route:remove")
    @Log(title = "AI路由", businessType = BusinessType.DELETE)
    @DeleteMapping("/{routeIds}")
    public R<Void> remove(@PathVariable Long[] routeIds) {
        return toAjax(configService.deleteRouteByIds(routeIds));
    }

}
