package com.lucky.ai.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiAgentBo;
import com.lucky.ai.domain.dto.AgentChatRequest;
import com.lucky.ai.domain.vo.AiAgentVo;
import com.lucky.ai.service.IAgentChatService;
import com.lucky.ai.service.IAiAgentService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.domain.R;
import com.lucky.common.core.utils.ServletUtils;
import com.lucky.common.log.annotation.Log;
import com.lucky.common.log.enums.BusinessType;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.redis.annotation.RepeatSubmit;
import com.lucky.common.web.core.BaseController;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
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
        return R.ok(agentService.queryAgentPage(bo, pageQuery));
    }

    /**
     * 查询启用智能体下拉
     */
    @SaCheckPermission("ai:agent:list")
    @GetMapping("/option")
    public R<List<AiAgentVo>> option() {
        return R.ok(agentService.queryAgentList());
    }

    /**
     * 智能体详情
     */
    @SaCheckPermission("ai:agent:list")
    @GetMapping("/{agentId}")
    public R<AiAgentVo> getInfo(@PathVariable Long agentId) {
        return R.ok(agentService.queryAgentById(agentId));
    }

    /**
     * 新增智能体
     */
    @SaCheckPermission("ai:agent:add")
    @Log(title = "AI智能体", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Valid @RequestBody AiAgentBo bo) {
        return toAjax(agentService.insertAgent(bo));
    }

    /**
     * 修改智能体
     */
    @SaCheckPermission("ai:agent:edit")
    @Log(title = "AI智能体", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Valid @RequestBody AiAgentBo bo) {
        return toAjax(agentService.updateAgent(bo));
    }

    /**
     * 删除智能体
     */
    @SaCheckPermission("ai:agent:remove")
    @Log(title = "AI智能体", businessType = BusinessType.DELETE)
    @DeleteMapping("/{agentIds}")
    public R<Void> remove(@PathVariable Long[] agentIds) {
        return toAjax(agentService.deleteAgentByIds(agentIds));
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
