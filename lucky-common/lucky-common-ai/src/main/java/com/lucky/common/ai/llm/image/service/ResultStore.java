package com.lucky.common.ai.llm.image.service;

/**
 * 结果存储器
 *
 * @author lucky
 */
public interface ResultStore {

    /**
     * 成功回调
     *
     * @param id     ID主键
     * @param result 结果
     */
    void onSuccess(Long id, String result);

    /**
     * 失败回调
     *
     * @param id      ID主键
     * @param message 信息
     */
    void onFailure(Long id, String message);

}
