package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiApiKeyBo;
import com.lucky.ai.domain.vo.AiApiKeyVo;
import com.lucky.ai.service.IAiApiKeyService;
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
 * AI 密钥管理
 * <p>
 * 接口不返回密钥明文，列表与详情均为脱敏值。
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/key")
public class AiApiKeyController extends BaseController {

    private final IAiApiKeyService apiKeyService;

    /**
     * 分页查询密钥列表
     */
    @SaCheckPermission("ai:key:list")
    @GetMapping("/list")
    public R<PageResult<AiApiKeyVo>> list(AiApiKeyBo bo, PageQuery pageQuery) {
        return R.ok(apiKeyService.queryPage(bo, pageQuery));
    }

    /**
     * 查询密钥下拉列表
     */
    @SaCheckPermission("ai:key:list")
    @GetMapping("/option")
    public R<List<AiApiKeyVo>> option(Long providerId) {
        return R.ok(apiKeyService.queryList(providerId));
    }

    /**
     * 新增密钥
     */
    @SaCheckPermission("ai:key:add")
    @Log(title = "AI密钥", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Validated(AddGroup.class) @RequestBody AiApiKeyBo bo) {
        return toAjax(apiKeyService.insert(bo));
    }

    /**
     * 修改密钥，密钥留空表示保持原值
     */
    @SaCheckPermission("ai:key:edit")
    @Log(title = "AI密钥", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody AiApiKeyBo bo) {
        return toAjax(apiKeyService.update(bo));
    }

    /**
     * 删除密钥
     */
    @SaCheckPermission("ai:key:remove")
    @Log(title = "AI密钥", businessType = BusinessType.DELETE)
    @DeleteMapping("/{keyIds}")
    public R<Void> remove(@NotEmpty(message = "主键不能为空") @PathVariable Long[] keyIds) {
        return toAjax(apiKeyService.deleteByIds(keyIds));
    }

}
