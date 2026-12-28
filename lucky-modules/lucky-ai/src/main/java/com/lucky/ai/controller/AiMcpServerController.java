package com.lucky.ai.controller;

import jakarta.validation.constraints.NotNull;
import com.lucky.ai.domain.vo.McpToolVo;
import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiMcpServerBo;
import com.lucky.ai.domain.vo.AiMcpServerVo;
import com.lucky.ai.service.IAiMcpServerService;
import com.lucky.common.core.domain.PageResult;
import com.lucky.common.core.domain.R;
import com.lucky.common.core.validate.AddGroup;
import com.lucky.common.core.validate.EditGroup;
import com.lucky.common.log.annotation.Log;
import com.lucky.common.log.enums.BusinessType;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.redis.annotation.RepeatSubmit;
import com.lucky.common.web.core.BaseController;
import dev.langchain4j.agent.tool.ToolSpecification;
import jakarta.validation.constraints.NotEmpty;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * AI MCP 服务管理
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/mcp")
public class AiMcpServerController extends BaseController {

    private final IAiMcpServerService mcpServerService;

    /**
     * 分页查询 MCP 服务
     */
    @SaCheckPermission("ai:mcp:list")
    @GetMapping("/list")
    public R<PageResult<AiMcpServerVo>> list(AiMcpServerBo bo, PageQuery pageQuery) {
        return R.ok(mcpServerService.queryPage(bo, pageQuery));
    }

    /**
     * 查询启用 MCP 服务下拉
     */
    @SaCheckPermission("ai:mcp:list")
    @GetMapping("/option")
    public R<List<AiMcpServerVo>> option() {
        return R.ok(mcpServerService.queryList());
    }

    /**
     * 新增 MCP 服务
     */
    @SaCheckPermission("ai:mcp:add")
    @Log(title = "MCP服务", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Validated(AddGroup.class) @RequestBody AiMcpServerBo bo) {
        return toAjax(mcpServerService.insert(bo));
    }

    /**
     * 修改 MCP 服务
     */
    @SaCheckPermission("ai:mcp:edit")
    @Log(title = "MCP服务", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody AiMcpServerBo bo) {
        return toAjax(mcpServerService.update(bo));
    }

    /**
     * 删除 MCP 服务
     */
    @SaCheckPermission("ai:mcp:remove")
    @Log(title = "MCP服务", businessType = BusinessType.DELETE)
    @DeleteMapping("/{serverIds}")
    public R<Void> remove(@NotEmpty(message = "主键不能为空") @PathVariable Long[] serverIds) {
        return toAjax(mcpServerService.deleteByIds(serverIds));
    }

    /**
     * 预览某个 MCP 服务提供的工具列表
     * <p>
     * 供配置页确认连接是否正常；服务不可用时由服务层转换为业务异常抛出。
     */
    @SaCheckPermission("ai:mcp:list")
    @GetMapping("/{serverId}/tools")
    public R<List<McpToolVo>> tools(@NotNull(message = "主键不能为空") @PathVariable Long serverId) {
        List<ToolSpecification> tools = mcpServerService.listTools(serverId);
        return R.ok(tools.stream().map(tool -> {
            McpToolVo vo = new McpToolVo();
            vo.setName(tool.name());
            vo.setDescription(tool.description() == null ? "" : tool.description());
            return vo;
        }).toList());
    }

}
