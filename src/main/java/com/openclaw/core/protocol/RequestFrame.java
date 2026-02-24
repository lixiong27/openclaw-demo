package com.openclaw.core.protocol;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.Objects;

/**
 * 请求帧
 *
 * 客户端向服务器发起操作时使用。
 *
 * JSON 格式示例：
 * <pre>
 * {
 *   "type": "req",
 *   "id": "unique-request-id",
 *   "method": "connect",
 *   "params": {
 *     "minProtocol": 1,
 *     "maxProtocol": 1
 *   }
 * }
 * </pre>
 *
 * @see Frame
 * @see ResponseFrame
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RequestFrame implements Frame {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String TYPE = "req";

    private final String type;
    private final String id;
    private final String method;
    private final Map<String, Object> params;

    public RequestFrame(String type, String id, String method, Map<String, Object> params) {
        this.type = Objects.requireNonNull(type, "type cannot be null");
        this.id = Objects.requireNonNull(id, "id cannot be null");
        this.method = Objects.requireNonNull(method, "method cannot be null");
        this.params = params;

        if (!TYPE.equals(type)) {
            throw new IllegalArgumentException("RequestFrame type must be '" + TYPE + "'");
        }
    }

    // Getter methods

    public String getId() {
        return id;
    }

    public String getMethod() {
        return method;
    }

    public Map<String, Object> getParams() {
        return params;
    }

    /**
     * 创建请求帧（使用空参数）
     */
    public static RequestFrame create(String method) {
        return new RequestFrame(TYPE, generateId(), method, Map.of());
    }

    /**
     * 创建请求帧（带参数）
     */
    public static RequestFrame create(String method, Map<String, Object> params) {
        return new RequestFrame(TYPE, generateId(), method, params);
    }

    /**
     * 生成唯一的请求 ID
     */
    private static String generateId() {
        return System.currentTimeMillis() + "-" + (int)(Math.random() * 10000);
    }

    @Override
    public String getType() {
        return TYPE;
    }

    @Override
    public String toJson() {
        try {
            return MAPPER.writeValueAsString(this);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize RequestFrame", e);
        }
    }

    /**
     * 从 JSON 字符串解析请求帧
     */
    public static RequestFrame fromJson(String json) {
        try {
            return MAPPER.readValue(json, RequestFrame.class);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to parse RequestFrame from JSON", e);
        }
    }
}
