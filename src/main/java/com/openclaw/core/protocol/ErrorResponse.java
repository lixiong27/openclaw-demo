package com.openclaw.core.protocol;

import java.util.Objects;

/**
 * 错误信息
 *
 * 用于响应帧中表示请求处理失败的情况。
 */
public record ErrorResponse(
    String code,
    String message
) {
    /**
     * 创建错误响应
     *
     * @param code 错误代码，如 "INVALID_PARAMS", "NOT_FOUND"
     * @param message 错误描述
     */
    public ErrorResponse {
        Objects.requireNonNull(code, "code cannot be null");
        Objects.requireNonNull(message, "message cannot be null");
    }

    /**
     * 常用错误代码
     */
    public static class Codes {
        /** 无效的请求参数 */
        public static final String INVALID_PARAMS = "INVALID_PARAMS";
        /** 请求的方法不存在 */
        public static final String METHOD_NOT_FOUND = "METHOD_NOT_FOUND";
        /** 内部服务器错误 */
        public static final String INTERNAL_ERROR = "INTERNAL_ERROR";
        /** 未授权 */
        public static final String UNAUTHORIZED = "UNAUTHORIZED";
    }

    /**
     * 创建参数无效错误
     */
    public static ErrorResponse invalidParams(String message) {
        return new ErrorResponse(Codes.INVALID_PARAMS, message);
    }

    /**
     * 创建方法不存在错误
     */
    public static ErrorResponse methodNotFound(String method) {
        return new ErrorResponse(Codes.METHOD_NOT_FOUND, "Method not found: " + method);
    }

    /**
     * 创建内部错误
     */
    public static ErrorResponse internalError(String message) {
        return new ErrorResponse(Codes.INTERNAL_ERROR, message);
    }

    /**
     * 创建未授权错误
     */
    public static ErrorResponse unauthorized(String message) {
        return new ErrorResponse(Codes.UNAUTHORIZED, message);
    }
}
