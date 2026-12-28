package com.lucky.common.rag.storage;

/**
 * 文档原始文件存储 SPI
 * <p>
 * 默认提供本地磁盘实现，生产环境可注册对象存储等其他实现替换：
 * 自动装配使用 {@code @ConditionalOnMissingBean}，外部实现存在时优先生效。
 *
 * @author lucky
 */
public interface DocumentStorage {

    /**
     * 保存文件
     *
     * @param docId    文档ID
     * @param fileName 原始文件名
     * @param bytes    文件内容
     * @return 存储路径
     */
    String save(long docId, String fileName, byte[] bytes);

    /**
     * 读取文件
     *
     * @param path 存储路径
     * @return 文件内容
     */
    byte[] read(String path);

    /**
     * 删除文件，忽略异常
     *
     * @param path 存储路径
     */
    void delete(String path);

}
