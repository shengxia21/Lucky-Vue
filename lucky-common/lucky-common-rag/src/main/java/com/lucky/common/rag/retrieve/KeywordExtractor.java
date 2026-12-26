package com.lucky.common.rag.retrieve;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 检索关键词抽取
 * <p>
 * 关键词召回依赖子串匹配，直接把整句自然语言传下去几乎匹配不到任何分片。
 * 这里做轻量抽取：编号、数字与英文词整体保留；中文按疑问词、虚词与语气助词切分，
 * 较长的片段再切成二元组——中文没有空格，二元组足以覆盖大多数专有名词，
 * 且不依赖外部分词库，内核仍可独立选装。
 *
 * @author lucky
 */
public final class KeywordExtractor {

    /**
     * 单次检索最多使用的关键词数量，避免长问句拼出过大的 OR 条件
     */
    private static final int MAX_KEYWORDS = 10;

    private static final int MIN_TOKEN_LENGTH = 2;

    /**
     * 多字疑问词与虚词，按长度从长到短匹配，避免短词先切断长词
     */
    private static final List<String> STOP_PHRASES = List.of(
        "可不可以", "介绍一下", "解释一下", "告诉我", "有哪些", "是什么", "在哪里", "有没有",
        "是不是", "能不能", "为什么", "怎么样", "请问一下",
        "怎么", "如何", "怎样", "什么", "哪些", "哪个", "哪里", "哪儿", "是否", "能否", "可否",
        "可以", "需要", "应该", "请问", "一下", "以及", "或者", "还是", "关于", "对于", "多少",
        "多久", "何时", "为何", "帮我", "我们", "你们", "这个", "那个", "这些", "那些"
    ).stream().sorted(Comparator.comparingInt(String::length).reversed()).toList();

    /**
     * 语气助词与疑问代词，拆开后不会破坏常见专业词的语义
     */
    private static final String STOP_CHARS = "的了吗呢吧啊呀么嘛哦嗯哪着";

    /**
     * 英文停用词
     */
    private static final Set<String> EN_STOP_WORDS = Set.of(
        "the", "a", "an", "is", "are", "was", "were", "be", "been", "to", "of", "and", "or",
        "in", "on", "at", "for", "with", "how", "what", "why", "which", "who", "can", "could",
        "should", "please", "do", "does", "did", "it", "this", "that", "i", "you", "we", "my",
        "me", "about", "from", "by", "as", "if", "then", "than", "not", "no", "yes"
    );

    private KeywordExtractor() {
    }

    /**
     * 从查询中抽取关键词
     *
     * @param query 原始查询文本
     * @return 去重后的关键词列表；查询为空或没有可用词时返回空列表
     */
    public static List<String> extract(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        // 全角转半角并小写，编号与英文按同一口径匹配（数据库侧使用 ILIKE）
        String normalized = Normalizer.normalize(query, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        Set<String> asciiKeywords = new LinkedHashSet<>();
        Set<String> cjkKeywords = new LinkedHashSet<>();
        StringBuilder ascii = new StringBuilder();
        StringBuilder cjk = new StringBuilder();
        for (int i = 0; i < normalized.length(); i++) {
            char ch = normalized.charAt(i);
            if (isAsciiTokenChar(ch)) {
                flushCjk(cjk, cjkKeywords);
                ascii.append(ch);
            } else if (isCjk(ch)) {
                flushAscii(ascii, asciiKeywords);
                cjk.append(ch);
            } else {
                flushAscii(ascii, asciiKeywords);
                flushCjk(cjk, cjkKeywords);
            }
        }
        flushAscii(ascii, asciiKeywords);
        flushCjk(cjk, cjkKeywords);

        // 编号与英文专有名词的信号最强，优先保留，其次是中文词
        List<String> keywords = new ArrayList<>(MAX_KEYWORDS);
        for (String keyword : asciiKeywords) {
            addKeyword(keywords, keyword);
        }
        for (String keyword : cjkKeywords) {
            addKeyword(keywords, keyword);
        }
        return List.copyOf(keywords);
    }

    private static boolean isAsciiTokenChar(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9') || ch == '.' || ch == '_' || ch == '-';
    }

    private static boolean isCjk(char ch) {
        return Character.UnicodeScript.of(ch) == Character.UnicodeScript.HAN;
    }

    private static void flushAscii(StringBuilder builder, Set<String> keywords) {
        if (builder.isEmpty()) {
            return;
        }
        String token = stripConnectors(builder.toString());
        builder.setLength(0);
        if (token.length() >= MIN_TOKEN_LENGTH && !EN_STOP_WORDS.contains(token)) {
            keywords.add(token);
        }
    }

    private static void flushCjk(StringBuilder builder, Set<String> keywords) {
        if (builder.isEmpty()) {
            return;
        }
        String run = builder.toString();
        builder.setLength(0);
        for (String phrase : STOP_PHRASES) {
            run = run.replace(phrase, " ");
        }
        StringBuilder segment = new StringBuilder();
        for (int i = 0; i < run.length(); i++) {
            char ch = run.charAt(i);
            if (Character.isWhitespace(ch) || STOP_CHARS.indexOf(ch) >= 0) {
                addCjkSegment(segment, keywords);
                segment.setLength(0);
            } else {
                segment.append(ch);
            }
        }
        addCjkSegment(segment, keywords);
    }

    /**
     * 处理一段连续中文：两字以内整体保留，更长的切为二元组提高召回
     */
    private static void addCjkSegment(StringBuilder segment, Set<String> keywords) {
        String text = segment.toString();
        if (text.length() < MIN_TOKEN_LENGTH) {
            return;
        }
        if (text.length() <= 2) {
            keywords.add(text);
            return;
        }
        for (int i = 0; i + 2 <= text.length(); i++) {
            keywords.add(text.substring(i, i + 2));
        }
    }

    private static String stripConnectors(String token) {
        int start = 0;
        int end = token.length();
        while (start < end && isConnector(token.charAt(start))) {
            start++;
        }
        while (end > start && isConnector(token.charAt(end - 1))) {
            end--;
        }
        return token.substring(start, end);
    }

    private static boolean isConnector(char ch) {
        return ch == '.' || ch == '_' || ch == '-';
    }

    private static void addKeyword(List<String> keywords, String keyword) {
        if (keywords.size() < MAX_KEYWORDS && !keywords.contains(keyword)) {
            keywords.add(keyword);
        }
    }

}
