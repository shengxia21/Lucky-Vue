package com.lucky.ai.rag.storage;

import com.lucky.common.core.exception.ServiceException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;

/**
 * 文档本地存储
 * <p>
 * 使用本地磁盘保存原始文件，便于重新解析。生产环境可替换为 OSS 实现。
 *
 * @author lucky
 */
@Slf4j
@Component
public class DocumentStorage {

    private final Path root;

    public DocumentStorage(@Value("${lucky.ai.rag.upload-dir:./data/ai-docs}") String uploadDir) {
        this.root = Paths.get(uploadDir).toAbsolutePath().normalize();
    }

    /**
     * 保存文件
     *
     * @param docId    文档ID
     * @param fileName 原始文件名
     * @param bytes    文件内容
     * @return 存储路径
     */
    public String save(long docId, String fileName, byte[] bytes) {
        try {
            Files.createDirectories(root);
            String safeName = sanitize(fileName);
            Path target = root.resolve(docId + "_" + safeName).normalize();
            if (!target.startsWith(root)) {
                throw new ServiceException("文件名非法");
            }
            Files.write(target, bytes);
            return target.toString();
        } catch (IOException e) {
            log.error("文档保存失败 docId={}", docId, e);
            throw new ServiceException("文档保存失败：" + e.getMessage());
        }
    }

    /**
     * 读取文件
     */
    public byte[] read(String path) {
        if (path == null || path.isBlank()) {
            throw new ServiceException("文档原始文件不存在，请重新上传");
        }
        Path target = Paths.get(path).toAbsolutePath().normalize();
        if (!target.startsWith(root) || !Files.exists(target)) {
            throw new ServiceException("文档原始文件不存在，请重新上传");
        }
        try {
            return Files.readAllBytes(target);
        } catch (IOException e) {
            throw new ServiceException("文档读取失败：" + e.getMessage());
        }
    }

    /**
     * 删除文件，忽略异常
     */
    public void delete(String path) {
        if (path == null || path.isBlank()) {
            return;
        }
        try {
            Path target = Paths.get(path).toAbsolutePath().normalize();
            if (target.startsWith(root)) {
                Files.deleteIfExists(target);
            }
        } catch (IOException e) {
            log.warn("文档删除失败：{}", path, e);
        }
    }

    private String sanitize(String fileName) {
        String name = fileName == null ? "document" : fileName;
        int index = name.lastIndexOf('.');
        String base = index > 0 ? name.substring(0, index) : name;
        String ext = index > 0 ? name.substring(index).toLowerCase(Locale.ROOT) : "";
        base = base.replaceAll("[\\\\/:*?\"<>|\\s]", "_");
        if (base.length() > 60) {
            base = base.substring(0, 60);
        }
        return base + ext;
    }

}
