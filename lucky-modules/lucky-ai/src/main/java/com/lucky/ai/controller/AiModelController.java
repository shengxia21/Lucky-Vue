package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiModelBo;
import com.lucky.ai.domain.vo.AiModelVo;
import com.lucky.ai.service.IAiModelService;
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
import jakarta.validation.constraints.NotNull;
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
@ConditionalOnAiEnabled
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
     * <p>
     * 管理面：配置类表单需要看到全量模型。
     */
    @SaCheckPermission("ai:model:list")
    @GetMapping("/option")
    public R<List<AiModelVo>> option(String modelType) {
        return R.ok(modelService.queryList(modelType));
    }

    /**
     * 查询当前用户可使用的模型
     * <p>
     * 使用面：对话页选模型时按资源授权收窄，避免选中后才在调用链被拒。
     */
    @GetMapping("/usable")
    public R<List<AiModelVo>> usable(String modelType) {
        return R.ok(modelService.queryUsableList(modelType));
    }

    /**
     * 获取模型详情
     */
    @SaCheckPermission("ai:model:query")
    @GetMapping("/{modelId}")
    public R<AiModelVo> getInfo(@NotNull(message = "主键不能为空") @PathVariable Long modelId) {
        return R.ok(modelService.queryById(modelId));
    }

    /**
     * 新增模型
     */
    @SaCheckPermission("ai:model:add")
    @Log(title = "AI模型", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Validated(AddGroup.class) @RequestBody AiModelBo bo) {
        return toAjax(modelService.insert(bo));
    }

    /**
     * 修改模型
     */
    @SaCheckPermission("ai:model:edit")
    @Log(title = "AI模型", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody AiModelBo bo) {
        return toAjax(modelService.update(bo));
    }

    /**
     * 删除模型
     */
    @SaCheckPermission("ai:model:remove")
    @Log(title = "AI模型", businessType = BusinessType.DELETE)
    @DeleteMapping("/{modelIds}")
    public R<Void> remove(@NotEmpty(message = "主键不能为空") @PathVariable Long[] modelIds) {
        return toAjax(modelService.deleteByIds(modelIds));
    }

}
