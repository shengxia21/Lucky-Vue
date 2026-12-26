package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiToolBo;
import com.lucky.ai.domain.vo.AiToolVo;
import com.lucky.ai.service.IAiToolService;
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
 * AI 工具管理
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/tool")
public class AiToolController extends BaseController {

    private final IAiToolService toolService;

    /**
     * 分页查询工具
     */
    @SaCheckPermission("ai:tool:list")
    @GetMapping("/list")
    public R<PageResult<AiToolVo>> list(AiToolBo bo, PageQuery pageQuery) {
        return R.ok(toolService.queryPage(bo, pageQuery));
    }

    /**
     * 查询启用工具下拉
     */
    @SaCheckPermission("ai:tool:list")
    @GetMapping("/option")
    public R<List<AiToolVo>> option() {
        return R.ok(toolService.queryList());
    }

    /**
     * 工具详情
     */
    @SaCheckPermission("ai:tool:list")
    @GetMapping("/{toolId}")
    public R<AiToolVo> getInfo(@NotNull(message = "主键不能为空") @PathVariable Long toolId) {
        return R.ok(toolService.queryById(toolId));
    }

    /**
     * 新增工具
     */
    @SaCheckPermission("ai:tool:add")
    @Log(title = "AI工具", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Validated(AddGroup.class) @RequestBody AiToolBo bo) {
        return toAjax(toolService.insert(bo));
    }

    /**
     * 修改工具
     */
    @SaCheckPermission("ai:tool:edit")
    @Log(title = "AI工具", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody AiToolBo bo) {
        return toAjax(toolService.update(bo));
    }

    /**
     * 删除工具
     */
    @SaCheckPermission("ai:tool:remove")
    @Log(title = "AI工具", businessType = BusinessType.DELETE)
    @DeleteMapping("/{toolIds}")
    public R<Void> remove(@NotEmpty(message = "主键不能为空") @PathVariable Long[] toolIds) {
        return toAjax(toolService.deleteByIds(toolIds));
    }

}
