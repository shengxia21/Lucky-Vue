package com.lucky.ai.controller.chat;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.query.conversation.AiChatConversationCreateMyQuery;
import com.lucky.ai.domain.query.conversation.AiChatConversationPinnedMyQuery;
import com.lucky.ai.domain.query.conversation.AiChatConversationQuery;
import com.lucky.ai.domain.query.conversation.AiChatConversationUpdateMyQuery;
import com.lucky.ai.domain.vo.conversation.AiChatConversationVO;
import com.lucky.ai.service.IAiChatConversationService;
import com.lucky.common.core.domain.R;
import com.lucky.common.log.annotation.Log;
import com.lucky.common.log.enums.BusinessType;
import com.lucky.common.mybatis.core.controller.BaseController;
import com.lucky.common.mybatis.core.page.PageQuery;
import com.lucky.common.mybatis.core.page.TableDataInfo;
import jakarta.annotation.Resource;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * AI 聊天对话Controller
 *
 * @author lucky
 */
@RestController
@RequestMapping("/ai/chat/conversation")
public class AiChatConversationController extends BaseController {

    @Resource
    private IAiChatConversationService chatConversationService;

    /**
     * 获得【我的】聊天对话列表
     */
    @GetMapping("/my/list")
    public R<List<AiChatConversationVO>> myList() {
        List<AiChatConversationVO> list = chatConversationService.selectMyChatConversationList();
        transService.transBatch(list);
        return R.ok(list);
    }

    /**
     * 获得【我的】聊天对话
     */
    @GetMapping("/my/{id}")
    public R<AiChatConversationVO> getMyInfo(@PathVariable Long id) {
        AiChatConversationVO vo = chatConversationService.selectMyChatConversationById(id);
        transService.transOne(vo);
        return R.ok(vo);
    }

    /**
     * 创建【我的】聊天对话
     */
    @Log(title = "创建【我的】聊天对话", businessType = BusinessType.INSERT)
    @PostMapping("/my")
    public R<Long> addMy(@RequestBody AiChatConversationCreateMyQuery query) {
        return R.ok(chatConversationService.insertMyChatConversation(query));
    }

    /**
     * 更新【我的】聊天对话
     */
    @Log(title = "更新【我的】聊天对话", businessType = BusinessType.UPDATE)
    @PutMapping("/my")
    public R<Void> editMy(@Validated @RequestBody AiChatConversationUpdateMyQuery query) {
        return toAjax(chatConversationService.updateMyChatConversation(query));
    }

    /**
     * 删除【我的】聊天对话
     */
    @Log(title = "删除【我的】聊天对话", businessType = BusinessType.DELETE)
    @DeleteMapping("/my/{ids}")
    public R<Void> removeMy(@PathVariable Long[] ids) {
        return toAjax(chatConversationService.deleteMyChatConversationByIds(ids));
    }

    /**
     * 置顶/取消置顶【我的】聊天对话
     */
    @Log(title = "置顶【我的】聊天对话", businessType = BusinessType.UPDATE)
    @PutMapping("/my/pinned")
    public R<Void> editMyPinned(@Validated @RequestBody AiChatConversationPinnedMyQuery query) {
        return toAjax(chatConversationService.updateMyChatConversationPinned(query));
    }

    // ========== 对话管理 ==========

    /**
     * 获取对话分页列表
     */
    @SaCheckPermission("ai:chat-conversation:list")
    @GetMapping("/list")
    public TableDataInfo<AiChatConversationVO> list(PageQuery pageQuery, AiChatConversationQuery query) {
        TableDataInfo<AiChatConversationVO> page = chatConversationService.selectChatConversationList(pageQuery, query);
        transService.transBatch(page.getRows());
        return page;
    }

}
