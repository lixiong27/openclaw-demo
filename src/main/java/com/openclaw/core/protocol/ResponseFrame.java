package com.openclaw.core.protocol;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Objects;

/**
 * 响应帧
 *
 * 服务器响应客户端请求时使用。
 *
 * JSON 格式示例（成功）：
 * <pre>
 * {
 *   "type": "res",
 *   "id": "unique-request-id",
 *   "result": {
 *     "protocol": 1,
 *     "serverId": "demo-server"
 *   }
 * }
 * </pre>
 *
 * JSON 格式示例（错误）：
 * <pre>
 * {
 *   "type": "res",
 *   "id": "unique-request-id",
 *   "error": {
 *     "code": "INVALID_PARAMS",
 *     "message": "Invalid connection parameters"
 *   }
 * }
 * </pre>
 *
 * @see Frame
 * @see RequestFrame
 * @see ErrorResponse
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ResponseFrame implements Frame {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String TYPE = "res";

    private final String type;
    private final String id;
    private final Object result;
    private final ErrorResponse error;

    public ResponseFrame(String type, String id, Object result, ErrorResponse error) {
        this.type = Objects.requireNonNull(type, "type cannot be null");
        this.id = Objects.requireNonNull(id, "id cannot be null");
        this.result = result;
        this.error = error;

        if (!TYPE.equals(type)) {
            throw new IllegalArgumentException("ResponseFrame type must be '" + TYPE + "'");
        }
        // result 和 error 不能同时为 null 或同时非 null
        if ((result == null) == (error == null)) {
            throw new IllegalArgumentException("Either result or error must be set, but not both");
        }
    }

    // Getter methods
    @Override
    public String getType() {
        return type;
    }

    public String getId() {
        return id;
    }

    public Object getResult() {
        return result;
    }

    public ErrorResponse getError() {
        return error;
    }

    @Override
    public String toJson() {
        try {
            return MAPPER.writeValueAsString(this);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize ResponseFrame", e);
        }
    }

    /**
     * 创建成功响应
     */
    public static ResponseFrame success(String id, Object result) {
        return new ResponseFrame(TYPE, id, result, null);
    }

    /**
     * 创建错误响应
     */
    public static ResponseFrame error(String id, ErrorResponse error) {
        return new ResponseFrame(TYPE, id, null, error);
    }

    /**
     * 判断是否为成功响应
     */
    public boolean isSuccess() {
        return result != null;
    }

    /**
     * 从 JSON 字符串解析响应帧
     */
    public static ResponseFrame fromJson(String json) {
        try {
            return MAPPER.readValue(json, ResponseFrame.class);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to parse ResponseFrame from JSON", e);
        }
    }
}