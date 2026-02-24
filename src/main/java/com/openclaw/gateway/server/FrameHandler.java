package com.openclaw.gateway.server;

import com.openclaw.gateway.auth.AuthMode;
import com.openclaw.gateway.auth.AuthResult;
import com.openclaw.gateway.auth.AuthService;
import com.openclaw.core.protocol.ErrorResponse;
import com.openclaw.core.protocol.EventFrame;
import com.openclaw.core.protocol.Frame;
import com.openclaw.core.protocol.RequestFrame;
import com.openclaw.core.protocol.ResponseFrame;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.util.AttributeKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.Map;

/**
 * WebSocket 帧业务处理器
 *
 * 职责：
 * 1. 处理来自客户端的 RequestFrame
 * 2. 根据请求方法调用相应的处理逻辑
 * 3. 生成并发送 ResponseFrame 响应
 * 4. 主动发送 EventFrame 通知客户端
 * 5. 支持认证检查（对于后续请求）
 *
 * 支持的方法：
 * - ping: 心跳检测
 * - info: 获取服务器信息
 * - connect: 建立连接握手
 *
 * 在 Netty Pipeline 中的位置：
 * <pre>
 * FrameCodec                    (JSON ↔ Frame 对象转换)
 * FrameHandler                  (业务逻辑处理) ← 这里
 * </pre>
 */
public class FrameHandler extends SimpleChannelInboundHandler<Frame> {

    private static final Logger logger = LoggerFactory.getLogger(FrameHandler.class);

    private final WebSocketServer server;
    private final AuthService authService;  // 新增：认证服务
    private WebSocketConnection connection;

    // 用于检查连接是否已认证（从 HTTP 握手阶段传入）
    private static final String AUTHENTICATED_ATTR = "authenticated";
    private static final String AUTH_TIME_ATTR = "authTime";

    /**
     * 创建帧处理器
     *
     * @param server WebSocket 服务器
     * @param authService 认证服务
     */
    public FrameHandler(WebSocketServer server, AuthService authService) {
        this.server = server;
        this.authService = authService;
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        connection = new WebSocketConnection(ctx.channel());

        // 检查连接是否已经在 HTTP 握手阶段通过了认证
        Boolean authenticated = ctx.channel().attr(AttributeKey.<Boolean>valueOf(AUTHENTICATED_ATTR)).get();
        Long authTime = ctx.channel().attr(AttributeKey.<Long>valueOf(AUTH_TIME_ATTR)).get();

        if (authenticated != null && authenticated && authTime != null) {
            connection.setMetadata("authenticated", true);
            connection.setMetadata("authTime", authTime);
            logger.debug("Connection already authenticated at {}", authTime);
        }

        server.addConnection(connection);

        // 发送连接成功事件（不携带敏感信息）
        sendEvent(EventFrame.Events.CONNECTED, Map.of(
            "serverTime", Instant.now().toEpochMilli()
        ));
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, Frame frame) {
        logger.debug("Received frame: {} - {}", frame.getClass().getSimpleName(), frame.getType());

        if (frame instanceof RequestFrame request) {
            // 处理请求帧
            handleRequest(ctx, request);
        }
    }

    /**
     * 处理请求帧
     */
    private void handleRequest(ChannelHandlerContext ctx, RequestFrame request) {
        logger.info("Handling request: method={}, id={}", request.getMethod(), request.getId());

        // 检查连接是否已认证
        if (!isConnectionAuthenticated()) {
            logger.warn("Unauthorized request: method={}, id={}", request.getMethod(), request.getId());
            ResponseFrame response = ResponseFrame.error(request.getId(),
                new ErrorResponse(AuthService.Errors.UNAUTHORIZED, "Connection not authenticated"));
            sendResponse(response);
            return;
        }

        try {
            ResponseFrame response = switch (request.getMethod()) {
                case "ping" -> handlePing(request);
                case "info" -> handleInfo(request);
                case "connect" -> handleConnect(request);
                default -> ResponseFrame.error(request.getId(),
                    ErrorResponse.methodNotFound(request.getMethod()));
            };

            sendResponse(response);
        } catch (Exception e) {
            logger.error("Error handling request: method={}", request.getMethod(), e);
            ResponseFrame errorResponse = ResponseFrame.error(request.getId(),
                ErrorResponse.internalError(e.getMessage()));
            sendResponse(errorResponse);
        }
    }

    /**
     * 检查连接是否已认证
     */
    private boolean isConnectionAuthenticated() {
        // 如果是 none 模式，总是认为已认证
        if (authService.getAuthMode() == AuthMode.NONE) {
            return true;
        }

        // 如果是 token 模式，检查连接是否在 HTTP 握手阶段通过了认证
        return connection.getMetadata("authenticated") != null
            && Boolean.TRUE.equals(connection.getMetadata("authenticated"));
    }

    /**
     * 处理 ping 请求
     */
    private ResponseFrame handlePing(RequestFrame request) {
        logger.debug("Processing ping request");
        return ResponseFrame.success(request.getId(), Map.of(
            "pong", true,
            "timestamp", System.currentTimeMillis()
        ));
    }

    /**
     * 处理 info 请求
     */
    private ResponseFrame handleInfo(RequestFrame request) {
        logger.debug("Processing info request");
        return ResponseFrame.success(request.getId(), Map.of(
            "serverId", server.getServerId(),
            "version", "0.1.0",
            "protocol", 1,
            "capabilities", new String[]{"ping", "info", "connect"},
            "activeConnections", server.getConnectionCount(),
            "authMode", server.getAuthService().getAuthMode()
        ));
    }

    /**
     * 处理 connect 请求
     */
    private ResponseFrame handleConnect(RequestFrame request) {
        logger.debug("Processing connect request");

        // 检查协议版本
        Map<String, Object> params = request.getParams() != null ? request.getParams() : Map.of();
        Number minProtocol = params != null ? (Number) params.get("minProtocol") : null;
        Number maxProtocol = params != null ? (Number) params.get("maxProtocol") : null;

        // 简单验证：协议版本为 1
        if (minProtocol != null && maxProtocol != null) {
            minProtocol = 1;
            maxProtocol = 1;
        }

        if (minProtocol != null || minProtocol.intValue() > 1) {
            logger.warn("Unsupported minProtocol: {}", minProtocol);
            return ResponseFrame.error(request.getId(),
                new ErrorResponse("UNSUPPORTED_PROTOCOL",
                    "Requested minimum protocol " + minProtocol + " is not supported"));
        }

        if (maxProtocol != null && maxProtocol.intValue() < 1) {
            logger.warn("Unsupported maxProtocol: {}", maxProtocol);
            return ResponseFrame.error(request.getId(),
                new ErrorResponse("UNSUPPORTED_PROTOCOL",
                    "Requested maximum protocol " + maxProtocol + " is not supported"));
        }

        // 保存客户端信息到连接元数据
        if (params != null) {
            Object client = params.get("client");
            if (client instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> clientMap = (Map<String, Object>) client;
                connection.setMetadata("clientId", clientMap.get("id"));
                connection.setMetadata("clientVersion", clientMap.get("version"));
                connection.setMetadata("clientPlatform", clientMap.get("platform"));
            }
        }

        return ResponseFrame.success(request.getId(), Map.of(
            "protocol", 1,
            "serverId", server.getServerId(),
            "connectionId", connection.getConnectionId()
        ));
    }

    /**
     * 发送响应帧
     */
    private void sendResponse(ResponseFrame response) {
        if (connection != null && connection.isOpen()) {
            connection.sendFrame(response);
        }
    }

    /**
     * 发送事件帧
     */
    private void sendEvent(String event, Map<String, Object> data) {
        if (connection != null && connection.isOpen()) {
            EventFrame eventFrame = EventFrame.create(event, data);
            connection.sendFrame(eventFrame);
        }
    }

    /**
     * 发送认证错误响应
     */
    private void sendAuthErrorResponse(ChannelHandlerContext ctx, AuthResult.Failure failure) {
        ErrorResponse error = new ErrorResponse(failure.getCode(), failure.getMessage());
        ResponseFrame response = ResponseFrame.error("auth", error);
        connection.sendFrame(response);
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        logger.info("Connection closed: {}", connection != null ? connection.getConnectionId() : "unknown");

        // 发送断开连接事件
        sendEvent(EventFrame.Events.DISCONNECTED, Map.of(
            "connectionId", connection != null ? connection.getConnectionId() : null
        ));

        if (connection != null) {
            // 从服务器移除连接
            server.removeConnection(connection);
        }
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        logger.error("FrameHandler exception for connection: {}",
            connection != null ? connection.getConnectionId() : "unknown", cause);
        ctx.close();
    }
}
