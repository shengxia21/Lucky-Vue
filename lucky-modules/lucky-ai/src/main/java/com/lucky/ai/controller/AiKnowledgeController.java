package com.lucky.ai.controller;

import com.lucky.ai.config.ConditionalOnAiEnabled;

import cn.dev33.satoken.annotation.SaCheckPermission;
import com.lucky.ai.domain.bo.AiDocumentBo;
import com.lucky.ai.domain.bo.AiKnowledgeBaseBo;
import com.lucky.ai.domain.vo.AiDocumentVo;
import com.lucky.ai.domain.vo.AiKnowledgeBaseVo;
import com.lucky.ai.rag.RagService;
import com.lucky.ai.rag.retrieve.RetrievedChunk;
import com.lucky.ai.service.IAiDocumentService;
import com.lucky.ai.service.IAiKnowledgeBaseService;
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
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * AI 知识库管理
 *
 * @author lucky
 */
@Validated
@RequiredArgsConstructor
@ConditionalOnAiEnabled
@RestController
@RequestMapping("/ai/kb")
public class AiKnowledgeController extends BaseController {

    private final IAiKnowledgeBaseService knowledgeBaseService;
    private final IAiDocumentService documentService;
    private final RagService ragService;

    /**
     * 分页查询知识库
     */
    @SaCheckPermission("ai:kb:list")
    @GetMapping("/list")
    public R<PageResult<AiKnowledgeBaseVo>> list(AiKnowledgeBaseBo bo, PageQuery pageQuery) {
        return R.ok(knowledgeBaseService.queryPage(bo, pageQuery));
    }

    /**
     * 查询启用知识库下拉
     * <p>
     * 管理面：用于配置类表单，需要看到全量才能配置资源授权。
     */
    @SaCheckPermission("ai:kb:list")
    @GetMapping("/option")
    public R<List<AiKnowledgeBaseVo>> option() {
        return R.ok(knowledgeBaseService.queryList());
    }

    /**
     * 查询当前用户可使用的知识库
     * <p>
     * 使用面：问答、Agent 配置等消费场景的下拉，按资源授权收窄。
     */
    @GetMapping("/usable")
    public R<List<AiKnowledgeBaseVo>> usable() {
        return R.ok(knowledgeBaseService.queryUsableList());
    }

    /**
     * 知识库详情
     */
    @SaCheckPermission("ai:kb:list")
    @GetMapping("/{kbId}")
    public R<AiKnowledgeBaseVo> getInfo(@NotNull(message = "主键不能为空") @PathVariable Long kbId) {
        return R.ok(knowledgeBaseService.queryById(kbId));
    }

    /**
     * 新增知识库
     */
    @SaCheckPermission("ai:kb:add")
    @Log(title = "AI知识库", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping
    public R<Void> add(@Validated(AddGroup.class) @RequestBody AiKnowledgeBaseBo bo) {
        return toAjax(knowledgeBaseService.insert(bo));
    }

    /**
     * 修改知识库
     */
    @SaCheckPermission("ai:kb:edit")
    @Log(title = "AI知识库", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PutMapping
    public R<Void> edit(@Validated(EditGroup.class) @RequestBody AiKnowledgeBaseBo bo) {
        return toAjax(knowledgeBaseService.update(bo));
    }

    /**
     * 删除知识库，级联删除文档与向量
     */
    @SaCheckPermission("ai:kb:remove")
    @Log(title = "AI知识库", businessType = BusinessType.DELETE)
    @DeleteMapping("/{kbIds}")
    public R<Void> remove(@NotEmpty(message = "主键不能为空") @PathVariable Long[] kbIds) {
        return toAjax(knowledgeBaseService.deleteByIds(kbIds));
    }

    /**
     * 分页查询知识库文档
     */
    @SaCheckPermission("ai:kb:list")
    @GetMapping("/doc/list")
    public R<PageResult<AiDocumentVo>> docList(AiDocumentBo bo, PageQuery pageQuery) {
        return R.ok(documentService.queryPage(bo, pageQuery));
    }

    /**
     * 查询知识库下的文档下拉，供选择类表单使用
     */
    @SaCheckPermission("ai:kb:list")
    @GetMapping("/doc/option")
    public R<List<AiDocumentVo>> docOption(@RequestParam Long kbId) {
        return R.ok(documentService.queryOptionList(kbId));
    }

    /**
     * 上传文档并异步建立索引
     */
    @SaCheckPermission("ai:kb:upload")
    @Log(title = "AI知识库文档", businessType = BusinessType.INSERT)
    @RepeatSubmit()
    @PostMapping("/{kbId}/doc")
    public R<Void> upload(@PathVariable Long kbId, @RequestParam("file") MultipartFile file) {
        return toAjax(documentService.upload(kbId, file));
    }

    /**
     * 重新解析文档
     */
    @SaCheckPermission("ai:kb:upload")
    @Log(title = "AI知识库文档", businessType = BusinessType.UPDATE)
    @RepeatSubmit()
    @PostMapping("/doc/{docId}/reindex")
    public R<Void> reindex(@PathVariable Long docId) {
        return toAjax(documentService.reindex(docId));
    }

    /**
     * 删除文档
     */
    @SaCheckPermission("ai:kb:remove")
    @Log(title = "AI知识库文档", businessType = BusinessType.DELETE)
    @DeleteMapping("/doc/{docIds}")
    public R<Void> removeDoc(@NotEmpty(message = "主键不能为空") @PathVariable Long[] docIds) {
        return toAjax(documentService.deleteByIds(docIds));
    }

    /**
     * 检索测试
     */
    @SaCheckPermission("ai:kb:search")
    @GetMapping("/search")
    public R<List<RetrievedChunk>> search(@RequestParam(required = false) Long kbId,
                                          @RequestParam String query,
                                          @RequestParam(required = false) Integer topK) {
        return R.ok(ragService.search(kbId, query, topK));
    }

}
