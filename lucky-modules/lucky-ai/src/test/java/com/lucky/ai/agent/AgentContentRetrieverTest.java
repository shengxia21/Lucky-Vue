package com.lucky.ai.agent;

import com.lucky.ai.rag.retrieve.HybridRetriever;
import com.lucky.ai.rag.retrieve.RetrievedChunk;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.query.Query;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 智能体内容检索器
 * <p>
 * 把智能体绑定的全部知识库交给混合检索器，而不是只取第一个；
 * 不可访问的知识库由 HybridRetriever 过滤，这里只锁装配参数。
 *
 * @author lucky
 */
class AgentContentRetrieverTest {

    @Test
    @DisplayName("绑定多个知识库时全部传给混合检索器，检索结果全部注入上下文")
    void passesAllBoundKnowledgeBasesToRetriever() {
        HybridRetriever retriever = mock(HybridRetriever.class);
        List<Long> kbIds = List.of(10L, 11L);
        when(retriever.retrieveIn("怎么申请退款", 5, kbIds)).thenReturn(List.of(
            new RetrievedChunk(100L, 10L, "产品手册", 200L, "操作说明.md", 0, "产品内容", 0.9, 0.8, 0.1),
            new RetrievedChunk(101L, 11L, "售后政策", 201L, "退款政策.md", 0, "售后内容", 0.8, 0.7, 0.1)));
        AgentRuntime.AgentContentRetriever contentRetriever =
            new AgentRuntime.AgentContentRetriever(retriever, kbIds);

        List<Content> contents = contentRetriever.retrieve(Query.from("怎么申请退款"));

        verify(retriever).retrieveIn(eq("怎么申请退款"), eq(5), eq(kbIds));
        assertThat(contents).hasSize(2);
    }

}
