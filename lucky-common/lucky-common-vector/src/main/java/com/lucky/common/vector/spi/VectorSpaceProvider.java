package com.lucky.common.vector.spi;

import com.lucky.common.vector.model.VectorSpace;

import java.util.List;

/**
 * 向量空间提供者
 * <p>
 * 内核不知道业务侧有哪些向量模型，启动预热需要由业务实现本接口：
 * 读取模型配置后返回「模型ID + 维度」组成的向量空间。
 * <p>
 * 没有实现该接口时跳过预热，运行期仍由 {@link com.lucky.common.vector.spi.VectorStore#ensureSpace}
 * 兜底建表，不影响功能。
 *
 * @author lucky
 */
@FunctionalInterface
public interface VectorSpaceProvider {

    /**
     * 需要预热的向量空间，返回空集合表示跳过
     */
    List<VectorSpace> vectorSpaces();

}
