package com.lucky.common.rag.parse;

import com.lucky.common.core.exception.ServiceException;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;

/**
 * 文档解析器
 * <p>
 * 支持 PDF（文本层）、Word（docx）、纯文本与 Markdown。
 * 扫描件 PDF 无文本层，解析结果为空，会明确报错而不是静默产出空知识库。
 *
 * @author lucky
 */
@Slf4j
public class DocumentParser {

    /**
     * 支持解析的文件扩展名，上传校验与解析器共用同一口径
     */
    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of("pdf", "docx", "txt", "md", "markdown", "csv", "log");

    /**
     * 当前支持的扩展名集合（小写）
     *
     * @return 不可变集合
     */
    public static Set<String> supportedExtensions() {
        return SUPPORTED_EXTENSIONS;
    }

    /**
     * 解析文档为纯文本
     *
     * @param bytes    文件字节
     * @param fileName 文件名，用于判断类型
     */
    public ParsedDocument parse(byte[] bytes, String fileName) {
        String ext = extension(fileName);
        String text = switch (ext) {
            case "pdf" -> parsePdf(bytes);
            case "docx" -> parseDocx(bytes);
            case "txt", "md", "markdown", "csv", "log" -> new String(bytes, StandardCharsets.UTF_8);
            case "doc" -> throw new ServiceException("暂不支持 .doc 格式，请另存为 .docx 后上传");
            default -> throw new ServiceException("暂不支持的文件类型：" + ext);
        };
        String cleaned = clean(text);
        if (cleaned.isBlank()) {
            throw new ServiceException("文档未提取到有效文本，可能是扫描件或空文件");
        }
        return new ParsedDocument(cleaned, cleaned.length());
    }

    private String parsePdf(byte[] bytes) {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            return stripper.getText(document);
        } catch (Exception e) {
            throw new ServiceException("PDF 解析失败：" + e.getMessage(), e);
        }
    }

    private String parseDocx(byte[] bytes) {
        StringBuilder builder = new StringBuilder();
        try (XWPFDocument document = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            document.getParagraphs().forEach(paragraph -> builder.append(paragraph.getText()).append('\n'));
            for (XWPFTable table : document.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    for (XWPFTableCell cell : row.getTableCells()) {
                        builder.append(cell.getText()).append(" | ");
                    }
                    builder.append('\n');
                }
            }
            return builder.toString();
        } catch (Exception e) {
            throw new ServiceException("Word 解析失败：" + e.getMessage(), e);
        }
    }

    /**
     * 文本清洗：统一换行、去掉控制字符、压缩连续空行
     */
    private String clean(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\r\n", "\n")
            .replace('\r', '\n')
            .replaceAll("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F]", "")
            .replaceAll("[ \\t\\u00A0]+", " ")
            .replaceAll("\\n{3,}", "\n\n")
            .trim();
    }

    private String extension(String fileName) {
        if (fileName == null || !fileName.contains(".")) {
            return "";
        }
        return fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
    }

}
