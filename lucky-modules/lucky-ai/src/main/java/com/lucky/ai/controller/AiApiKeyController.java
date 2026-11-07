package com.lucky.ai.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiApiKeyBo;
import com.lucky.ai.domain.vo.AiApiKeyVo;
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
 * AI 密钥管理
 * <p>
 * 接口不返回密钥明文，列表与详情均为脱敏值。
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@RestController
@RequestMapping("/ai/key")
public class AiApiKeyController extends BaseController {

    private final IAiModelConfigService configService;

    /**
     * 分页查询密钥列表
     */
    @SaCheckPermission("ai:key:list")
    @GetMapping("/list")
    public R<PageResult<AiApiKeyVo>> list(AiApiKeyBo bo, PageQuery pageQuery) {
        return R.ok(configService.queryKeyPage(bo, pageQuery));
    }

    /**
     * 查询密钥下拉列表
     */
    @SaCheckPermission("ai:key:list")
    @GetMapping("/option")
    public R<List<AiApiKeyVo>> option(Long providerId) {
        return R.ok(configService.queryKeyList(providerId));
    }

    /**
     * 新增密钥
     */
    @SaCheckPermission("ai:key:add")
    @Log(title = "AI密钥", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Valid @RequestBody AiApiKeyBo bo) {
        return toAjax(configService.insertKey(bo));
    }

    /**
     * 修改密钥，密钥留空表示保持原值
     */
    @SaCheckPermission("ai:key:edit")
    @Log(title = "AI密钥", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Valid @RequestBody AiApiKeyBo bo) {
        return toAjax(configService.updateKey(bo));
    }

    /**
     * 删除密钥
     */
    @SaCheckPermission("ai:key:remove")
    @Log(title = "AI密钥", businessType = BusinessType.DELETE)
    @DeleteMapping("/{keyIds}")
    public R<Void> remove(@PathVariable Long[] keyIds) {
        return toAjax(configService.deleteKeyByIds(keyIds));
    }

}
