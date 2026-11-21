package com.lucky.ai.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiModelBo;
import com.lucky.ai.domain.vo.AiModelVo;
import com.lucky.ai.service.IAiModelService;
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
 * AI 模型管理
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/ai/model")
public class AiModelController extends BaseController {

    private final IAiModelService modelService;

    /**
     * 分页查询模型列表
     */
    @SaCheckPermission("ai:model:list")
    @GetMapping("/list")
    public R<PageResult<AiModelVo>> list(AiModelBo bo, PageQuery pageQuery) {
        return R.ok(modelService.queryPage(bo, pageQuery));
    }

    /**
     * 查询启用模型，可按类型过滤，用于下拉选择
     */
    @SaCheckPermission("ai:model:list")
    @GetMapping("/option")
    public R<List<AiModelVo>> option(String modelType) {
        return R.ok(modelService.queryList(modelType));
    }

    /**
     * 获取模型详情
     */
    @SaCheckPermission("ai:model:query")
    @GetMapping("/{modelId}")
    public R<AiModelVo> getInfo(@PathVariable Long modelId) {
        return R.ok(modelService.queryById(modelId));
    }

    /**
     * 新增模型
     */
    @SaCheckPermission("ai:model:add")
    @Log(title = "AI模型", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Valid @RequestBody AiModelBo bo) {
        return toAjax(modelService.insert(bo));
    }

    /**
     * 修改模型
     */
    @SaCheckPermission("ai:model:edit")
    @Log(title = "AI模型", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Valid @RequestBody AiModelBo bo) {
        return toAjax(modelService.update(bo));
    }

    /**
     * 删除模型
     */
    @SaCheckPermission("ai:model:remove")
    @Log(title = "AI模型", businessType = BusinessType.DELETE)
    @DeleteMapping("/{modelIds}")
    public R<Void> remove(@PathVariable Long[] modelIds) {
        return toAjax(modelService.deleteByIds(modelIds));
    }

}
