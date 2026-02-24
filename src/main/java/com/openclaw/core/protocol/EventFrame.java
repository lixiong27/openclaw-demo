package com.openclaw.core.protocol;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.Map;
import java.util.Objects;

/**
 * 事件帧
 *
 * 服务器主动推送消息时使用。
 *
 * JSON 格式示例：
 * <pre>
 * {
 *   "type": "evt",
 *   "event": "connected",
 *   "data": {
 *     "serverTime": 1705804800000
 *   }
 * }
 * </pre>
 *
 * @see Frame
 * @see RequestFrame
 * @see ResponseFrame
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class EventFrame implements Frame {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String TYPE = "evt";

    private final String type;
    private final String event;
    private final Map<String, Object> data;

    public EventFrame(String type, String event, Map<String, Object> data) {
        this.type = Objects.requireNonNull(type, "type cannot be null");
        this.event = Objects.requireNonNull(event, "event cannot be null");
        this.data = data != null ? data : Map.of();

        if (!TYPE.equals(type)) {
            throw new IllegalArgumentException("EventFrame type must be '" + TYPE + "'");
        }
    }

    // Getter methods
    @Override
    public String getType() {
        return type;
    }

    public String getEvent() {
        return event;
    }

    public Map<String, Object> getData() {
        return data;
    }

    @Override
    public String toJson() {
        try {
            return MAPPER.writeValueAsString(this);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize EventFrame", e);
        }
    }

    /**
     * 创建事件帧（无数据）
     */
    public static EventFrame create(String event) {
        return new EventFrame(TYPE, event, Map.of());
    }

    /**
     * 创建事件帧（带数据）
     */
    public static EventFrame create(String event, Map<String, Object> data) {
        return new EventFrame(TYPE, event, data);
    }

    /**
     * 从 JSON 字符串解析事件帧
     */
    public static EventFrame fromJson(String json) {
        try {
            return MAPPER.readValue(json, EventFrame.class);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to parse EventFrame from JSON", e);
        }
    }

    /**
     * 常用事件类型
     */
    public static class Events {
        /** 连接建立事件 */
        public static final String CONNECTED = "connected";
        /** 连接关闭事件 */
        public static final String DISCONNECTED = "disconnected";
        /** 心跳事件 */
        public static final String HEARTBEAT = "heartbeat";
    }
}