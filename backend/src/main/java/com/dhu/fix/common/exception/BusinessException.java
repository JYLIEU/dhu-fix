package com.dhu.fix.common.exception;

/**
 * 可预期的业务异常，code 同时作为 HTTP 状态码使用（如 400、404、409）。
 */
public class BusinessException extends RuntimeException {

    private final int code;

    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
    }

    public BusinessException(String message) {
        this(400, message);
    }

    public int getCode() {
        return code;
    }
}
