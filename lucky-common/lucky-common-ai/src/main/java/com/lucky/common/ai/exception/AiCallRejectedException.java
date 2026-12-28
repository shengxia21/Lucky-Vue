package com.lucky.common.ai.exception;

import com.lucky.common.core.exception.ServiceException;

import java.io.Serial;

/**
 * 调用前校验拒绝异常
 * <p>
 * 配额、风控等调用守卫在模型调用前拒绝时抛出的专用异常。降级链用它判断「校验拒绝、换模型也无用」，
 * 不再依赖某个业务异常基类，避免守卫换异常类型后静默触发无意义降级。
 * 继承 {@link ServiceException}，业务端全局异常处理可以直接把它作为可读业务提示返回。
 *
 * @author lucky
 */
public class AiCallRejectedException extends ServiceException {

    @Serial
    private static final long serialVersionUID = 1L;

    public AiCallRejectedException(String message) {
        super(message);
    }

    public AiCallRejectedException(String message, Throwable cause) {
        super(message, cause);
    }

}
