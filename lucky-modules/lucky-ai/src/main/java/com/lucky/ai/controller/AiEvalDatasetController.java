package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiEvalDatasetBo;
import com.lucky.ai.domain.vo.AiEvalDatasetVo;
import com.lucky.ai.service.IAiEvalDatasetService;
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
 * AI 评测数据集
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/eval/dataset")
public class AiEvalDatasetController extends BaseController {

    private final IAiEvalDatasetService datasetService;

    /**
     * 分页查询数据集列表
     */
    @SaCheckPermission("ai:eval:list")
    @GetMapping("/list")
    public R<PageResult<AiEvalDatasetVo>> list(AiEvalDatasetBo bo, PageQuery pageQuery) {
        return R.ok(datasetService.queryPage(bo, pageQuery));
    }

    /**
     * 查询启用中的数据集，用于下拉选择
     */
    @SaCheckPermission("ai:eval:list")
    @GetMapping("/option")
    public R<List<AiEvalDatasetVo>> option() {
        return R.ok(datasetService.queryList());
    }

    /**
     * 查询数据集详情
     */
    @SaCheckPermission("ai:eval:list")
    @GetMapping("/{datasetId}")
    public R<AiEvalDatasetVo> getInfo(@NotNull(message = "主键不能为空") @PathVariable Long datasetId) {
        return R.ok(datasetService.queryById(datasetId));
    }

    /**
     * 新增数据集
     */
    @SaCheckPermission("ai:eval:add")
    @Log(title = "AI评测数据集", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Validated(AddGroup.class) @RequestBody AiEvalDatasetBo bo) {
        return toAjax(datasetService.insert(bo));
    }

    /**
     * 修改数据集
     */
    @SaCheckPermission("ai:eval:edit")
    @Log(title = "AI评测数据集", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody AiEvalDatasetBo bo) {
        return toAjax(datasetService.update(bo));
    }

    /**
     * 删除数据集，级联删除其下用例
     */
    @SaCheckPermission("ai:eval:remove")
    @Log(title = "AI评测数据集", businessType = BusinessType.DELETE)
    @DeleteMapping("/{datasetIds}")
    public R<Void> remove(@NotEmpty(message = "主键不能为空") @PathVariable Long[] datasetIds) {
        return toAjax(datasetService.deleteByIds(datasetIds));
    }

}
