package com.lucky.ai.rag.parse;

/**
 * 解析结果
 *
 * @param text      纯文本内容
 * @param charCount 字符数
 * @author lucky
 */
public record ParsedDocument(String text, int charCount) {

}
