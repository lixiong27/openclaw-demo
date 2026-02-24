package com.openclaw.gateway.server;

import com.openclaw.gateway.auth.AuthResult;
import com.openclaw.gateway.auth.AuthService;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpHeaderNames;
import io.netty.handler.codec.http.HttpHeaderValues;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpUtil;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.util.AttributeKey;
import io.netty.util.CharsetUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/**
 * Demo HTTP 请求处理器
 *
 * 职责：
 * 1. 处理非 WebSocket 的 HTTP 请求（返回 demo 页面）
 * 2. 在 WebSocket 握手阶段验证认证
 * 3. 认证成功后通过 WebSocketServerProtocolHandler
 * 4. 认证失败时返回 HTTP 错误响应，不升级连接
 *
 * 在 Netty Pipeline 中的位置：
 * <pre>
 * ChunkedWriteHandler           - 支持大文件传输
 * DemoHttpHandler              - 处理 HTTP 请求 ← 这里
 * WebSocketServerProtocolHandler - WebSocket 协议升级
 * ...
 * </pre>
 *
 * @see AuthService
 * @see AuthResult
 */
public class DemoHttpHandler extends SimpleChannelInboundHandler<FullHttpRequest> {

    private static final Logger logger = LoggerFactory.getLogger(DemoHttpHandler.class);

    private final String websocketPath;
    private final AuthService authService;

    // 用于在连接升级后保存认证状态到 Channel 属性
    private static final String AUTHENTICATED_ATTR = "authenticated";
    private static final String AUTH_TIME_ATTR = "authTime";

    /**
     * 创建 Demo HTTP 处理器
     *
     * @param websocketPath WebSocket 路径
     * @param authService 认证服务
     */
    public DemoHttpHandler(String websocketPath, AuthService authService) {
        this.websocketPath = websocketPath;
        this.authService = authService;
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, FullHttpRequest request) {
        logger.debug("HTTP request: {} {}", request.method(), request.uri());

        // 如果是 WebSocket 升级请求
        if (isWebSocketUpgradeRequest(request)) {
            handleWebSocketUpgrade(ctx, request);
            return;
        }

        // 否则返回 Demo 页面
        sendDemoPage(ctx);
    }

    /**
     * 处理 WebSocket 升级请求
     */
    private void handleWebSocketUpgrade(ChannelHandlerContext ctx, FullHttpRequest request) {
        // 从请求头中获取认证信息
        String authHeader = request.headers().get(HttpHeaderNames.AUTHORIZATION);
        String providedToken = extractToken(authHeader);

        logger.debug("WebSocket upgrade request - auth header: {}, token present: {}",
                authHeader != null, providedToken != null);

        // 验证认证
        AuthResult result = authService.authenticate(providedToken);

        if (result instanceof AuthResult.Success) {
            // 认证成功：保存认证状态到 Channel 属性，传递给下一个 Handler
            logger.debug("Auth successful, saving to channel attributes");
            ctx.channel().attr(AttributeKey.<Boolean>valueOf(AUTHENTICATED_ATTR)).set(true);
            ctx.channel().attr(AttributeKey.<Long>valueOf(AUTH_TIME_ATTR)).set(System.currentTimeMillis());

            // 传递给下一个 Handler（WebSocketServerProtocolHandler）
            logger.debug("Passing to WebSocket upgrade handler");
            ctx.fireChannelRead(request.retain());
        } else {
            // 认证失败：发送 HTTP 错误响应，不升级连接
            AuthResult.Failure failure = (AuthResult.Failure) result;
            logger.warn("Auth failed: {} - {}", failure.getCode(), failure.getMessage());
            sendAuthErrorResponse(ctx, failure);
        }
    }

    /**
     * 判断是否为 WebSocket 升级请求
     */
    private boolean isWebSocketUpgradeRequest(FullHttpRequest request) {
        // 检查 Upgrade 头
        String upgradeHeader = request.headers().get(HttpHeaderNames.UPGRADE);
        if (upgradeHeader == null || !"websocket".equalsIgnoreCase(upgradeHeader.toString())) {
            return false;
        }

        // 检查 URI 路径
        String uri = request.uri();
        if (!uri.startsWith(websocketPath)) {
            return false;
        }

        return true;
    }

    /**
     * 从 Authorization 头提取 token
     *
     * 格式支持：
     * - "Bearer <token>"
     * - "<token>"
     */
    private String extractToken(String authHeader) {
        if (authHeader == null || authHeader.isEmpty()) {
            return null;
        }

        String token = authHeader;

        // 检查 Bearer 前缀
        if (authHeader.toLowerCase().startsWith("bearer ")) {
            token = authHeader.substring(7).trim();
        }

        return token.isEmpty() ? null : token;
    }

    /**
     * 发送认证错误响应
     */
    private void sendAuthErrorResponse(ChannelHandlerContext ctx, AuthResult.Failure failure) {
        FullHttpResponse response = new DefaultFullHttpResponse(
            HttpVersion.HTTP_1_1,
            HttpResponseStatus.UNAUTHORIZED,  // 401 Unauthorized
            io.netty.buffer.Unpooled.copiedBuffer(
                buildErrorResponse(failure.getCode(), failure.getMessage()),
                CharsetUtil.UTF_8
            )
        );

        response.headers()
            .set(HttpHeaderNames.CONTENT_TYPE, "application/json; charset=UTF-8")
            .set(HttpHeaderNames.CONNECTION, HttpHeaderValues.CLOSE);  // 强制关闭连接

        ctx.writeAndFlush(response).addListener(ChannelFutureListener.CLOSE);
    }

    /**
     * 构建错误响应 JSON
     */
    private String buildErrorResponse(String code, String message) {
        return """
            {
              "type": "error",
              "error": {
                "code": "%s",
                "message": "%s"
              }
            }
            """.formatted(code, message);
    }

    /**
     * 返回 Demo 页面
     */
    private void sendDemoPage(ChannelHandlerContext ctx) {
        FullHttpResponse response = new DefaultFullHttpResponse(
            HttpVersion.HTTP_1_1,
            HttpResponseStatus.OK,
            io.netty.buffer.Unpooled.copiedBuffer(
                DEMO_HTML,
                CharsetUtil.UTF_8
            )
        );

        response.headers()
            .set(HttpHeaderNames.CONTENT_TYPE, "text/html; charset=UTF-8")
            .set(HttpHeaderNames.CONTENT_LENGTH, response.content().readableBytes());

        // 保持连接
        boolean keepAlive = HttpUtil.isKeepAlive(response);
        if (keepAlive) {
            response.headers().set(HttpHeaderNames.CONNECTION, HttpHeaderValues.KEEP_ALIVE);
        }

        ctx.writeAndFlush(response);
    }

    /**
     * Demo 页面 HTML（含认证 UI）
     */
    private static final String DEMO_HTML = """
        <!DOCTYPE html>
        <html>
        <head>
            <meta charset="UTF-8">
            <title>OpenClaw Demo - 模块2: 认证层</title>
            <style>
                body {
                    font-family: 'Monaco', 'Menlo', 'Ubuntu Mono', monospace;
                    padding: 20px;
                    background: #1e1e1e;
                    color: #d4d4d4;
                    margin: 0;
                }
                h1 { color: #4ec9b0; margin-bottom: 30px; }
                h2 { color: #569cd6; margin-top: 30px; margin-bottom: 15px; }
                .container { max-width: 1200px; margin: 0 auto; }
                .control-panel {
                    background: #252526;
                    padding: 20px;
                    border-radius: 8px;
                    margin-bottom: 20px;
                }
                .control-row {
                    display: flex;
                    align-items: center;
                    gap: 10px;
                    margin: 10px 0;
                }
                label {
                    color: #9cdcfe;
                    min-width: 120px;
                }
                input, select {
                    background: #3c3c3c;
                    border: 1px solid #555;
                    color: #d4d4d4;
                    padding: 8px 12px;
                    border-radius: 4px;
                    font-family: inherit;
                }
                input[type="text"] { width: 300px; }
                button {
                    background: #0e639c;
                    color: white;
                    border: none;
                    padding: 8px 16px;
                    border-radius: 4px;
                    cursor: pointer;
                    font-family: inherit;
                }
                button:hover { background: #1177bb; }
                button.disconnect { background: #c42b1c; }
                button:disconnect:hover { background: #d4474a; }
                .status-bar {
                    display: flex;
                    align-items: center;
                    gap: 10px;
                    padding: 10px;
                    background: #333;
                    border-radius: 4px;
                    margin-bottom: 15px;
                }
                .status-indicator {
                    width: 12px;
                    height: 12px;
                    border-radius: 50%;
                    background: #c42b1c;
                }
                .status-indicator.connected { background: #4ec9b0; }
                #output {
                    background: #1e1e1e;
                    border: 1px solid #555;
                    padding: 15px;
                    height: 400px;
                    overflow-y: auto;
                    border-radius: 4px;
                    font-size: 13px;
                }
                .frame { margin: 8px 0; padding: 8px; border-radius: 4px; }
                .req { background: #2d3a2d; border-left: 3px solid #4ec9b0; }
                .res { background: #2d2d3a; border-left: 3px solid #569cd6; }
                .evt { background: #3a2d2d; border-left: 3px solid #c42b1c; }
                .timestamp { color: #858585; font-size: 11px; }
                .method { color: #dcdcaa; font-weight: bold; }
                .error { color: #c42b1c; }
            </style>
        </head>
        <body>
            <div class="container">
                <h1>🦞 OpenClaw Demo - 模块2: 认证层</h1>

                <div class="control-panel">
                    <div class="status-bar">
                        <div id="statusIndicator" class="status-indicator"></div>
                        <span id="statusText">未连接</span>
                        <span id="authInfo" style="margin-left: auto; color: #858585;"></span>
                    </div>

                    <div class="control-row">
                        <label>认证模式：</label>
                        <select id="authMode" onchange="updateTokenInputVisibility()">
                            <option value="token">Token</option>
                            <option value="none">None</option>
                        </select>
                    </div>

                    <div class="control-row" id="tokenRow" style="display: none;">
                        <label>Token：</label>
                        <input type="text" id="authToken" placeholder="输入认证令牌...">
                    </div>

                    <div class="control-row">
                        <label>方法：</label>
                        <select id="method">
                            <option value="info">info</option>
                            <option value="ping">ping</option>
                            <option value="connect">connect</option>
                        </select>
                    </div>

                    <div class="control-row">
                        <label>参数 (JSON)：</label>
                        <input type="text" id="params" value='{}'>
                    </div>

                    <div class="control-row">
                        <button id="connectBtn" onclick="connect()">连接</button>
                        <button class="disconnect" id="disconnectBtn" onclick="disconnect()" disabled>断开连接</button>
                        <button id="sendBtn" onclick="sendRequest()" disabled>发送</button>
                        <button onclick="clearOutput()">清空输出</button>
                    </div>
                </div>

                <h2>消息日志</h2>
                <div id="output"></div>
            </div>

            <script>
                let ws = null;
                let connectionId = null;

                function updateTokenInputVisibility() {
                    const mode = document.getElementById('authMode').value;
                    const tokenRow = document.getElementById('tokenRow');
                    tokenRow.style.display = (mode === 'token') ? 'flex' : 'none';
                }

                function connect() {
                    if (ws && (ws.readyState === WebSocket.CONNECTING || ws.readyState === WebSocket.OPEN)) {
                        log('already connected', 'error');
                        return;
                    }

                    const mode = document.getElementById('authMode').value;
                    const authToken = document.getElementById('authToken').value;

                    // 构建连接 URL
                    let url = 'ws://localhost:18789/ws';
                    if (mode === 'token' && authToken) {
                        url += '?token=' + encodeURIComponent(authToken);
                    }

                    log('connecting to: ' + url, 'info');

                    ws = new WebSocket(url);

                    ws.onopen = () => {
                        updateStatus(true);
                        log('连接成功', 'evt');
                        // 连接成功后自动发送 connect 请求
                        sendConnect();
                    };

                    ws.onmessage = (event) => {
                        try {
                            const frame = JSON.parse(event.data);
                            if (frame.type === 'res') {
                                logResponse(frame);
                            } else if (frame.type === 'evt') {
                                logEvent(frame);
                            } else if (frame.type === 'error') {
                                log('Error: ' + frame.error.message, 'error');
                            }
                        } catch (e) {
                            log('Parse error: ' + e.message, 'error');
                        }
                    };

                    ws.onclose = () => {
                        updateStatus(false);
                        log('连接关闭', 'evt');
                        connectionId = null;
                    };

                    ws.onerror = (error) => {
                        log('连接错误: ' + error.message, 'error');
                        updateStatus(false);
                    };
                }

                function disconnect() {
                    if (ws) {
                        ws.close();
                    }
                }

                function sendConnect() {
                    if (!ws || ws.readyState !== WebSocket.OPEN) {
                        log('Not connected', 'error');
                        return;
                    }

                    const frame = {
                        type: 'req',
                        id: generateId(),
                        method: 'connect',
                        params: {
                            minProtocol: 1,
                            maxProtocol: 1,
                            client: {
                                id: 'web-demo-client',
                                version: '0.1.0',
                                platform: 'web'
                            }
                        }
                    };

                    logRequest(frame);
                    ws.send(JSON.stringify(frame));
                }

                function sendRequest() {
                    if (!ws || ws.readyState !== WebSocket.OPEN) {
                        log('Not connected', 'error');
                        return;
                    }

                    const method = document.getElementById('method').value;
                    let params;

                    try {
                        const paramsText = document.getElementById('params').value;
                        params = paramsText ? JSON.parse(paramsText) : {};
                    } catch (e) {
                        log('参数 JSON 格式错误: ' + e.message, 'error');
                        return;
                    }

                    const frame = {
                        type: 'req',
                        id: generateId(),
                        method: method,
                        params: params
                    };

                    logRequest(frame);
                    ws.send(JSON.stringify(frame));
                }

                function logRequest(frame) {
                    const output = document.getElementById('output');
                    const div = document.createElement('div');
                    div.className = 'frame req';
                    div.innerHTML = `
                        <span class="timestamp">[${new Date().toLocaleTimeString()}]</span>
                        <span class="method">REQ</span> ${frame.method}
                        ${Object.keys(frame.params).length > 0 ? ': ' + JSON.stringify(frame.params) : ''}
                        <br><small style="color: #858585;">id: ${frame.id}</small>
                    `;
                    output.appendChild(div);
                    output.scrollTop = output.scrollHeight;
                }

                function logResponse(frame) {
                    const output = document.getElementById('output');
                    const div = document.createElement('div');
                    div.className = 'frame res';

                    let content;
                    if (frame.result) {
                        content = JSON.stringify(frame.result);
                        // 更新连接 ID
                        if (frame.result.connectionId) {
                            connectionId = frame.result.connectionId;
                            document.getElementById('connectionId').textContent = 'ID: ' + connectionId;
                        }
                    } else if (frame.error) {
                        content = `<span class="error">${frame.error.code}: ${frame.error.message}</span>`;
                    }

                    div.innerHTML = `
                        <span class="timestamp">[${new Date().toLocaleTimeString()}]</span>
                        <span class="method">RES</span> ${content}
                        <br><small style="color: #858585;">id: ${frame.id}</small>
                    `;
                    output.appendChild(div);
                    output.scrollTop = output.scrollHeight;
                }

                function logEvent(frame) {
                    const output = document.getElementById('output');
                    const div = document.createElement('div');
                    div.className = 'frame evt';
                    div.innerHTML = `
                        <span class="timestamp">[${new Date().toLocaleTimeString()}]</span>
                        <span class="method">EVT</span> ${frame.event}
                        ${frame.data && Object.keys(frame.data).length > 0 ? ': ' + JSON.stringify(frame.data) : ''}
                    `;
                    output.appendChild(div);
                    output.scrollTop = output.scrollHeight;
                }

                function log(message, type) {
                    const output = document.getElementById('output');
                    const div = document.createElement('div');
                    div.className = 'frame';
                    if (type === 'error') {
                        div.style.borderLeftColor = '#c42b1c';
                    }
                    div.innerHTML = `<span class="timestamp">[${new Date().toLocaleTimeString()}]</span> ${message}`;
                    output.appendChild(div);
                    output.scrollTop = output.scrollHeight;
                }

                function clearOutput() {
                    document.getElementById('output').innerHTML = '';
                }

                function updateStatus(connected) {
                    const indicator = document.getElementById('statusIndicator');
                    const statusText = document.getElementById('statusText');
                    const connectBtn = document.getElementById('connectBtn');
                    const disconnectBtn = document.getElementById('disconnectBtn');
                    const sendBtn = document.getElementById('sendBtn');
                    const authInfo = document.getElementById('authInfo');

                    if (connected) {
                        indicator.className = 'status-indicator connected';
                        statusText.textContent = '已连接';
                        connectBtn.disabled = true;
                        disconnectBtn.disabled = false;
                        sendBtn.disabled = false;
                        authInfo.textContent = '✓ 已认证';
                    } else {
                        indicator.className = 'status-indicator';
                        statusText.textContent = '未连接';
                        connectBtn.disabled = false;
                        disconnectBtn.disabled = true;
                        sendBtn.disabled = true;
                        authInfo.textContent = '';
                    }
                }

                function generateId() {
                    return Date.now().toString(36) + Math.random().toString(36).substr(2, 9);
                }

                // 初始化 token 输入可见性
                updateTokenInputVisibility();
            </script>
        </body>
        </html>
        """;

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        logger.error("DemoHttpHandler exception", cause);
        ctx.close();
    }
}
