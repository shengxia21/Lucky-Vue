package com.lucky.ai.rag.index;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.lucky.ai.config.AiIndexExecutorConfig;
import com.lucky.ai.domain.AiDocument;
import com.lucky.ai.domain.AiKnowledgeBase;
import com.lucky.ai.enums.DocParseStatus;
import com.lucky.ai.mapper.AiDocumentMapper;
import com.lucky.ai.mapper.AiKnowledgeBaseMapper;
import com.lucky.ai.rag.EmbeddingService;
import com.lucky.common.rag.parse.DocumentParser;
import com.lucky.common.rag.parse.ParsedDocument;
import com.lucky.common.rag.parse.TextSplitter;
import com.lucky.common.rag.storage.DocumentStorage;
import com.lucky.common.vector.ChunkVector;
import com.lucky.common.vector.VectorSpace;
import com.lucky.common.vector.VectorStore;
import com.lucky.common.vector.config.VectorProperties;
import com.lucky.common.ai.model.AiCallContext;
import com.lucky.common.ai.model.AiCallContextHolder;
import com.lucky.common.core.exception.ServiceException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 文档索引服务
 * <p>
 * 负责把一份文档变成可分片检索的向量：解析 → 分片 → 向量化 → 写入向量库。
 * 整个过程是可重入的，重新解析会先清空旧分片再写入，避免重复数据。
 *
 * @author lucky
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DocumentIndexService {

    private static final int ERROR_MSG_MAX_LENGTH = 1000;

    private final AiDocumentMapper documentMapper;
    private final AiKnowledgeBaseMapper knowledgeBaseMapper;
    private final DocumentStorage documentStorage;
    private final DocumentParser documentParser;
    private final TextSplitter textSplitter;
    private final EmbeddingService embeddingService;
    private final VectorStore vectorStore;
    private final VectorProperties vectorProperties;

    /**
     * 异步索引，供上传接口调用
     * <p>
     * 走独立的 {@code aiIndexExecutor}：索引是分钟级批处理，不能和智能体对话抢线程。
     * <p>
     * 登录态只存在于请求线程，后台线程读不到，因此由调用方把用户与部门随任务带进来，
     * 在这里绑定到 {@link AiCallContextHolder}，向量化产生的调用日志才有归属。
     * 用完必须清理：线程池会复用线程，残留上下文会让下一个任务串用上一个用户的身份。
     *
     * @param docId   文档ID
     * @param context 请求线程抓取的调用上下文
     */
    @Async(AiIndexExecutorConfig.EXECUTOR_BEAN)
    public void indexAsync(Long docId, AiCallContext context) {
        AiCallContext previous = AiCallContextHolder.get();
        if (context != null) {
            AiCallContextHolder.set(context);
        }
        try {
            index(docId);
        } finally {
            if (context != null) {
                if (previous == null) {
                    AiCallContextHolder.clear();
                } else {
                    AiCallContextHolder.set(previous);
                }
            }
        }
    }

    /**
     * 执行索引
     *
     * @param docId 文档ID
     */
    public void index(Long docId) {
        AiDocument document = documentMapper.selectById(docId);
        if (document == null) {
            log.warn("文档不存在，跳过索引：{}", docId);
            return;
        }
        long startAt = System.currentTimeMillis();
        try {
            AiKnowledgeBase knowledgeBase = knowledgeBaseMapper.selectById(document.getKbId());
            if (knowledgeBase == null) {
                throw new ServiceException("知识库不存在");
            }
            markStatus(document, DocParseStatus.PARSING, null, null, null);

            byte[] bytes = documentStorage.read(document.getStoragePath());
            ParsedDocument parsed = documentParser.parse(bytes, document.getDocName());
            List<String> chunks = textSplitter.split(parsed.text(),
                knowledgeBase.getChunkSize(), knowledgeBase.getChunkOverlap());
            if (chunks.isEmpty()) {
                throw new ServiceException("分片结果为空，请检查文档内容");
            }

            List<float[]> vectors = embeddingService.embedAll(knowledgeBase.getEmbeddingModelId(), chunks);
            if (vectors.size() != chunks.size()) {
                throw new ServiceException("向量数量与分片数量不一致，请检查向量模型配置");
            }

            VectorSpace space = VectorSpace.of(vectorProperties.getTable(),
                knowledgeBase.getEmbeddingModelId(), knowledgeBase.getDimension());
            for (float[] vector : vectors) {
                if (vector.length != space.dimension()) {
                    throw new ServiceException("向量维度与模型配置不一致：期望 " + space.dimension()
                        + " 维，实际 " + vector.length + " 维，请核对模型的向量维度");
                }
            }

            vectorStore.deleteByDoc(space, docId);
            List<ChunkVector> chunkVectors = new ArrayList<>(chunks.size());
            for (int i = 0; i < chunks.size(); i++) {
                chunkVectors.add(new ChunkVector(
                    IdWorker.getId(),
                    knowledgeBase.getKbId(),
                    docId,
                    i,
                    chunks.get(i),
                    chunks.get(i).length(),
                    null,
                    vectors.get(i)
                ));
            }
            vectorStore.insertBatch(space, chunkVectors);

            markStatus(document, DocParseStatus.READY, null, chunkVectors.size(), parsed.charCount());
            log.info("文档索引完成 docId={} 分片={} 耗时={}ms", docId, chunkVectors.size(),
                System.currentTimeMillis() - startAt);
        } catch (Exception e) {
            log.error("文档索引失败 docId={}", docId, e);
            markStatus(document, DocParseStatus.FAILED, e.getMessage(), 0, 0);
        }
    }

    private void markStatus(AiDocument document, DocParseStatus status, String errorMsg,
                            Integer chunkCount, Integer charCount) {
        document.setParseStatus(status.getCode());
        if (errorMsg != null && !errorMsg.isBlank()) {
            document.setErrorMsg(errorMsg.length() > ERROR_MSG_MAX_LENGTH
                ? errorMsg.substring(0, ERROR_MSG_MAX_LENGTH) : errorMsg);
        } else if (status == DocParseStatus.FAILED) {
            // 异常没有 message 时也要给出可读原因，避免列表里只显示「失败」而无法排查
            document.setErrorMsg("解析失败，未返回具体原因");
        } else {
            // 重新解析进入「解析中」或成功「已就绪」时，必须清掉上一次的失败原因，
            // 否则页面会一直挂着旧错误（updateById 需要 errorMsg 声明 ALWAYS 才能写 NULL）
            document.setErrorMsg(null);
        }
        if (chunkCount != null) {
            document.setChunkCount(chunkCount);
        }
        if (charCount != null) {
            document.setCharCount(charCount);
        }
        documentMapper.updateById(document);
    }

}
