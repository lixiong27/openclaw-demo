package com.openclaw.core.protocol;

import java.util.Objects;

/**
 * 错误信息
 *
 * 用于响应帧中表示请求处理失败的情况。
 */
public class ErrorResponse {

    private final String code;
    private final String message;

    public ErrorResponse(String code, String message) {
        this.code = Objects.requireNonNull(code, "code cannot be null");
        this.message = Objects.requireNonNull(message, "message cannot be null");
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
        /** 需要认证 */
        public static final String AUTH_REQUIRED = "AUTH_REQUIRED";
        /** 无效的 token */
        public static final String INVALID_TOKEN = "INVALID_TOKEN";
        /** 不支持的协议版本 */
        public static final String UNSUPPORTED_PROTOCOL = "UNSUPPORTED_PROTOCOL";
    }

    /**
     * 创建无效参数错误
     */
    public static ErrorResponse invalidParams(String message) {
        return new ErrorResponse(Codes.INVALID_PARAMS, message);
    }

    /**
     * 创建方法未找到错误
     */
    public static ErrorResponse methodNotFound(String method) {
        return new ErrorResponse(Codes.METHOD_NOT_FOUND, "Method '" + method + "' not found");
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

    /**
     * 获取错误代码
     */
    public String getCode() {
        return code;
    }

    /**
     * 获取错误描述
     */
    public String getMessage() {
        return message;
    }

    @Override
    public String toString() {
        return "ErrorResponse{code='" + code + "', message='" + message + "'}";
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ErrorResponse that = (ErrorResponse) o;
        return code.equals(that.code) && message.equals(that.message);
    }

    @Override
    public int hashCode() {
        return Objects.hash(code, message);
    }
}