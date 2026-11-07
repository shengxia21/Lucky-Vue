package com.lucky.common.ai.exception;

import java.io.Serial;

/**
 * AI 调用异常
 *
 * @author lucky
 */
public class AiException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    public AiException(String message) {
        super(message);
    }

    public AiException(String message, Throwable cause) {
        super(message, cause);
    }

}
