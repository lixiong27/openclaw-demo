package com.openclaw.gateway.server;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openclaw.core.protocol.ErrorResponse;
import com.openclaw.core.protocol.EventFrame;
import com.openclaw.core.protocol.Frame;
import com.openclaw.core.protocol.RequestFrame;
import com.openclaw.core.protocol.ResponseFrame;
import io.netty.channel.ChannelHandlerContext;
import io.netty.handler.codec.MessageToMessageCodec;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * WebSocket 帧编解码器
 *
 * 职责：
 * 1. 将 TextWebSocketFrame 转换为 Frame 对象（解码）
 * 2. 将 Frame 对象转换为 TextWebSocketFrame（编码）
 *
 * 在 Netty Pipeline 中的位置：
 * - 位于 WebSocketServerProtocolHandler 之后
 * - 位于 FrameHandler 之前
 *
 * Pipeline 示例：
 * <pre>
 * WebSocketServerProtocolHandler  (处理 WebSocket 握手)
 * FrameCodec                    (JSON ↔ Frame 对象转换) ← 这里
 * FrameHandler                  (业务逻辑处理)
 * </pre>
 */
public class FrameCodec extends MessageToMessageCodec<TextWebSocketFrame, Frame> {

    private static final Logger logger = LoggerFactory.getLogger(FrameCodec.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    protected void encode(ChannelHandlerContext ctx, Frame frame, List<Object> out) {
        try {
            String json = frame.toJson();
            logger.debug("Encoding frame: {}", json);
            out.add(new TextWebSocketFrame(json));
        } catch (Exception e) {
            logger.error("Failed to encode frame", e);
            throw new RuntimeException("Frame encoding failed", e);
        }
    }

    @Override
    protected void decode(ChannelHandlerContext ctx, TextWebSocketFrame msg, List<Object> out) {
        try {
            String json = msg.text();
            logger.debug("Decoding frame: {}", json);

            // 解析 JSON 获取 type 字段
            String type = parseType(json);

            // 根据 type 创建对应的 Frame 对象
            Frame frame = switch (type) {
                case "req" -> RequestFrame.fromJson(json);
                case "res" -> ResponseFrame.fromJson(json);
                case "evt" -> EventFrame.fromJson(json);
                default -> {
                    logger.warn("Unknown frame type: {}", type);
                    // 返回错误响应
                    ErrorResponse error = new ErrorResponse(
                        "INVALID_FRAME_TYPE",
                        "Unknown frame type: " + type
                    );
                    out.add(ResponseFrame.error("decode-error", error));
                    yield null;
                }
            };

            if (frame != null) {
                out.add(frame);
            }
        } catch (JsonProcessingException e) {
            logger.error("Failed to parse JSON", e);
            ErrorResponse error = new ErrorResponse(
                "INVALID_JSON",
                "Failed to parse frame JSON: " + e.getOriginalMessage()
            );
            out.add(ResponseFrame.error("parse-error", error));
        } catch (Exception e) {
            logger.error("Failed to decode frame", e);
            ErrorResponse error = new ErrorResponse(
                "DECODE_ERROR",
                "Failed to decode frame: " + e.getMessage()
            );
            out.add(ResponseFrame.error("decode-error", error));
        }
    }

    /**
     * 从 JSON 字符串中解析 type 字段
     *
     * 使用 Jackson 的 tree model 只读取 type 字段，避免完整解析
     */
    private String parseType(String json) throws JsonProcessingException {
        return MAPPER.readTree(json).get("type").asText();
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        logger.error("FrameCodec exception", cause);
        ctx.close();
    }
}
