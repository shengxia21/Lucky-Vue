package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiAgentBo;
import com.lucky.ai.domain.dto.AgentChatRequest;
import com.lucky.ai.domain.vo.AiAgentVo;
import com.lucky.ai.service.IAgentChatService;
import com.lucky.ai.service.IAiAgentService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.domain.R;
import com.lucky.common.core.utils.ServletUtils;
import com.lucky.common.core.validate.AddGroup;
import com.lucky.common.core.validate.EditGroup;
import com.lucky.common.log.annotation.Log;
import com.lucky.common.log.enums.BusinessType;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.redis.annotation.RepeatSubmit;
import com.lucky.common.web.core.BaseController;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * AI 智能体管理
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/agent")
public class AiAgentController extends BaseController {

    private final IAiAgentService agentService;
    private final IAgentChatService agentChatService;

    /**
     * 分页查询智能体
     */
    @SaCheckPermission("ai:agent:list")
    @GetMapping("/list")
    public R<PageResult<AiAgentVo>> list(AiAgentBo bo, PageQuery pageQuery) {
        return R.ok(agentService.queryPage(bo, pageQuery));
    }

    /**
     * 查询启用智能体下拉
     * <p>
     * 管理面：用于配置类表单，需要看到全量才能配置资源授权。
     */
    @SaCheckPermission("ai:agent:list")
    @GetMapping("/option")
    public R<List<AiAgentVo>> option() {
        return R.ok(agentService.queryList());
    }

    /**
     * 查询当前用户可使用的智能体
     * <p>
     * 使用面：对话、评测等消费场景的下拉，按资源授权收窄。
     * 只要求登录，不要求 {@code ai:agent:list}——业务用户能对话不代表能管理智能体。
     */
    @GetMapping("/usable")
    public R<List<AiAgentVo>> usable() {
        return R.ok(agentService.queryUsableList());
    }

    /**
     * 智能体详情
     */
    @SaCheckPermission("ai:agent:list")
    @GetMapping("/{agentId}")
    public R<AiAgentVo> getInfo(@NotNull(message = "主键不能为空") @PathVariable Long agentId) {
        return R.ok(agentService.queryById(agentId));
    }

    /**
     * 新增智能体
     */
    @SaCheckPermission("ai:agent:add")
    @Log(title = "AI智能体", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Validated(AddGroup.class) @RequestBody AiAgentBo bo) {
        return toAjax(agentService.insert(bo));
    }

    /**
     * 修改智能体
     */
    @SaCheckPermission("ai:agent:edit")
    @Log(title = "AI智能体", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody AiAgentBo bo) {
        return toAjax(agentService.update(bo));
    }

    /**
     * 删除智能体
     */
    @SaCheckPermission("ai:agent:remove")
    @Log(title = "AI智能体", businessType = BusinessType.DELETE)
    @DeleteMapping("/{agentIds}")
    public R<Void> remove(@NotEmpty(message = "主键不能为空") @PathVariable Long[] agentIds) {
        return toAjax(agentService.deleteByIds(agentIds));
    }

    /**
     * 执行智能体对话
     * <p>
     * 事件类型：start、tool（工具调用过程）、message、done、error。
     */
    @SaCheckPermission("ai:agent:chat")
    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@Valid @RequestBody AgentChatRequest request, HttpServletResponse response) {
        ServletUtils.prepareSseResponse(response);
        return agentChatService.chat(request);
    }

}
