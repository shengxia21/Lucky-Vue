package com.lucky.common.rag.parse;

import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;

/**
 * 文本分片器
 * <p>
 * 按固定长度滑动切分，优先在句子边界断开，避免把一个完整句子劈成两半。
 * 相邻分片保留重叠，保证跨片语义不丢失。
 *
 * @author lucky
 */
@Slf4j
public class TextSplitter {

    /**
     * 分片大小下限，避免过小分片导致召回碎片化
     */
    private static final int MIN_CHUNK_SIZE = 100;

    /**
     * 重叠长度最多取分片大小的一半，避免步进过小导致分片无法推进
     */
    private static final int MAX_OVERLAP_DIVISOR = 2;

    /**
     * 分片
     *
     * @param text      原始文本
     * @param chunkSize 分片长度
     * @param overlap   重叠长度
     * @return 分片列表
     */
    public List<String> split(String text, int chunkSize, int overlap) {
        List<String> chunks = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return chunks;
        }
        int size = Math.max(chunkSize, MIN_CHUNK_SIZE);
        int step = Math.max(0, Math.min(overlap, size / MAX_OVERLAP_DIVISOR));
        int length = text.length();
        int start = 0;

        while (start < length) {
            int end = Math.min(start + size, length);
            if (end < length) {
                end = findBreakPoint(text, start, end, size);
            }
            String chunk = text.substring(start, end).trim();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
            if (end >= length) {
                break;
            }
            int next = end - step;
            start = Math.max(next, start + 1);
        }
        log.debug("文本分片完成：原长度 {}，分片数 {}", length, chunks.size());
        return chunks;
    }

    /**
     * 在 [start + size/2, end] 区间内从后向前寻找句子边界
     */
    private int findBreakPoint(String text, int start, int end, int size) {
        int lowerBound = start + Math.max(size / 2, 1);
        for (int i = end; i > lowerBound; i--) {
            if (isBoundary(text.charAt(i - 1))) {
                return i;
            }
        }
        return end;
    }

    private boolean isBoundary(char c) {
        return c == '\n' || c == '。' || c == '！' || c == '？' || c == '；'
            || c == '.' || c == '!' || c == '?' || c == ';';
    }

}
