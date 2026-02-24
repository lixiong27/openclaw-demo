# 模块 2: 认证层 (Authentication Layer)

## 目标

实现基础的认证功能，支持两种认证模式：
- **token**: 共享令牌验证
- **none**: 无需认证（调试/本地模式）

## 学习要点

### 1. WebSocket 握手与认证时机

**关键概念**：WebSocket 连接建立是 HTTP 升级过程

```
客户端                                 服务器
  │                                       │
  │  HTTP GET /ws HTTP/1.1            │
  │  Upgrade: websocket                 │
  │  Connection: Upgrade              │
  │  Sec-WebSocket-Key: dGhlIHNhbXB...  │
  │  Sec-WebSocket-Version: 13          │
  │  Authentication: Bearer <token>       │
  │  ──────────────────────────────────────>│
  │                                       │
  │  HTTP 101 Switching Protocols        │
  │  Upgrade: websocket                 │
  │  Connection: Upgrade              │
  │  Sec-WebSocket-Accept: s3pPLMBiT... │
  │<────────────────────────────────────────────│
  │                                       │
  │  WebSocket 帧数据传输              │
  └─────────────────────────────────────────────┘
```

**认证时机**：
1. **HTTP 握手阶段** - 在 `connect` 请求的 HTTP 头中验证
2. **失败立即关闭** - 如果认证失败，发送 HTTP 错误响应，不升级到 WebSocket
3. **认证成功后记录** - 在连接元数据中保存认证信息

### 2. 认证模式设计

| 模式 | 说明 | 验证方式 | 适用场景 |
|-------|------|---------|---------|
| **token** | 检查 `auth.token` 是否匹配配置的 token | 生产环境、需要安全控制 |
| **none** | 无需验证，允许所有连接 | 本地开发、调试 |

### 3. 安全考虑

**Token 认证安全**：
- 时间安全比较（防时序攻击）
- Token 存储在环境变量或配置文件（不硬编码）
- 避免 token 泄露到日志

**None 模式限制**：
- 仅适用于本地或可信网络
- 生产环境应禁用或通过防火墙限制

## 核心类设计

### 1. AuthMode - 认证模式枚举

```java
/**
 * 认证模式枚举
 */
public enum AuthMode {
    /** Token 认证模式 - 验证令牌匹配 */
    TOKEN,

    /** 无需认证模式 - 允许所有连接 */
    NONE
}
```

### 2. AuthResult - 认证结果

```java
/**
 * 认证结果
 */
public sealed interface AuthResult {
    /**
     * 认证成功
     */
    record Success() implements AuthResult {
    }

    /**
     * 认证失败
     */
    record Failure(
        String code,       // 错误码
        String message     // 错误信息
    ) implements AuthResult {
    }

    /**
     * 创建失败结果
     */
    static AuthResult failure(String code, String message) {
        return new Failure(code, message);
    }

    /**
     * 创建成功结果
     */
    static AuthResult success() {
        return new Success();
    }
}
```

### 3. AuthService - 认证服务

```java
/**
 * 认证服务
 *
 * 职责：
 * 1. 根据配置的认证模式执行验证
 * 2. 时间安全比较（防时序攻击）
 * 3. 提供认证失败时的错误信息
 */
public class AuthService {

    private static final Logger logger = LoggerFactory.getLogger(AuthService.class);
    private final AuthMode authMode;
    private final String expectedToken;

    // 错误代码
    public static final class Errors {
        public static final String UNAUTHORIZED = "UNAUTHORIZED";
        public static final String INVALID_TOKEN = "INVALID_TOKEN";
        public static final String AUTH_REQUIRED = "AUTH_REQUIRED";
        public static final String INTERNAL_ERROR = "INTERNAL_ERROR";
    }

    public AuthService(AuthMode mode, String token) {
        this.authMode = mode;
        this.expectedToken = token;
    }

    /**
     * 验证认证
     *
     * @param providedToken 提供的 token（可以为 null）
     * @return 认证结果
     */
    public AuthResult authenticate(String providedToken) {
        return switch (authMode) {
            case NONE -> AuthResult.success();
            case TOKEN -> validateToken(providedToken);
        };
    }

    /**
     * Token 验证
     */
    private AuthResult validateToken(String providedToken) {
        // 1. 检查是否提供了 token
        if (providedToken == null || providedToken.isEmpty()) {
            logger.warn("Auth failed: no token provided");
            return AuthResult.failure(
                Errors.AUTH_REQUIRED,
                "Token is required for authentication"
            );
        }

        // 2. 时间安全比较（防时序攻击）
        if (!constantTimeEquals(expectedToken, providedToken)) {
            logger.warn("Auth failed: invalid token");
            return AuthResult.failure(
                Errors.INVALID_TOKEN,
                "Invalid authentication token"
            );
        }

        // 3. Token 匹配
        logger.debug("Auth success: token validated");
        return AuthResult.success();
    }

    /**
     * 时间安全比较
     *
     * 用于防止时序攻击（Timing Attack）。
     * 无论比较结果如何，都遍历所有字符，不短路。
     */
    private boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return a == b;
        }

        int result = a.length() ^ b.length();
        int i = a.length();
        while (i-- > 0) {
            // 每次都进行完整比较，避免通过时间差异推测
            if (a.charAt(i) != b.charAt(i)) {
                result |= (a.charAt(i) ^ b.charAt(i)) & 0xFFFF;
            }
        }
        return result == 0;
    }

    /**
     * 获取当前认证模式
     */
    public AuthMode getAuthMode() {
        return authMode;
    }
}
```

## 集成架构

### 修改 WebSocketServer

```java
public class WebSocketServer {

    private final int port;
    private final String serverId;
    private final String websocketPath;
    // 新增：认证服务
    private final AuthService authService;

    public WebSocketServer(int port, String serverId, String websocketPath,
                      AuthMode authMode, String authToken) {
        this.port = port;
        this.serverId = serverId;
        this.websocketPath = websocketPath;
        this.authService = new AuthService(authMode, authToken);
    }
}
```

### 修改 DemoHttpHandler

在 HTTP 握手阶段验证认证：

```java
public class DemoHttpHandler extends SimpleChannelInboundHandler<FullHttpRequest> {

    private final String websocketPath;
    private final AuthService authService;

    public DemoHttpHandler(String websocketPath, AuthService authService) {
        this.websocketPath = websocketPath;
        this.authService = authService;
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, FullHttpRequest request) {
        logger.debug("HTTP request: {} {}", request.method(), request.uri());

        // 如果是 WebSocket 升级请求
        if (isWebSocketUpgradeRequest(request)) {
            // 从请求头中获取认证信息
            String authHeader = request.headers().get(HttpHeaderNames.AUTHORIZATION);
            String providedToken = extractToken(authHeader);

            // 验证认证
            AuthResult result = authService.authenticate(providedToken);

            if (result instanceof AuthResult.Success) {
                // 认证成功：传递给下一个 Handler（升级协议）
                logger.debug("Auth successful, passing to WebSocket upgrade");
                ctx.fireChannelRead(request.retain());
            } else {
                // 认证失败：发送 HTTP 错误响应，不升级连接
                AuthResult.Failure failure = (AuthResult.Failure) result;
                logger.warn("Auth failed: {} - {}", failure.code(), failure.message());
                sendAuthErrorResponse(ctx, failure);
            }
            return;
        }

        // 返回 Demo 页面
        sendDemoPage(ctx);
    }

    /**
     * 从 Authorization 头提取 token
     *
     * 格式: "Bearer <token>" 或直接 "<token>"
     */
    private String extractToken(String authHeader) {
        if (authHeader == null || authHeader.isEmpty()) {
            return null;
        }

        String token = authHeader;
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
                buildErrorResponse(failure.code(), failure.message())
            )
        );

        response.headers()
            .set(HttpHeaderNames.CONTENT_TYPE, "application/json; charset=UTF-8")
            .set(HttpHeaderNames.CONNECTION, HttpHeaderValues.CLOSE); // 强制关闭连接

        ctx.writeAndFlush(response).addListener(ChannelFutureListener.CLOSE);
    }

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
}
```

### 修改 FrameHandler

在 WebSocket 帧处理中支持后续请求的认证：

```java
public class FrameHandler extends SimpleChannelInboundHandler<Frame> {

    private final WebSocketServer server;
    private final AuthService authService;  // 新增
    private WebSocketConnection connection;

    public FrameHandler(WebSocketServer server, AuthService authService) {
        this.server = server;
        this.authService = authService;  // 保存认证服务
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        connection = new WebSocketConnection(ctx.channel());

        // 从 HTTP 握手阶段获取的认证信息（存储在 connection metadata）
        String authenticated = ctx.channel().attr(AttributeKey.valueOf("authenticated")).get();
        if (authenticated != null && authenticated.equals("true")) {
            connection.setMetadata("authenticated", true);
            connection.setMetadata("authTime", System.currentTimeMillis());
            logger.debug("Connection already authenticated");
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
            // 对于非 connect 请求，也进行简单的认证检查
            AuthResult result = authService.authenticate(null); // token 模式下需要提供 token

            if (result instanceof AuthResult.Success) {
                handleRequest(ctx, request);
            } else {
                sendAuthErrorResponse(ctx, (AuthResult.Failure) result);
            }
        }
    }

    private void sendAuthErrorResponse(ChannelHandlerContext ctx, AuthResult.Failure failure) {
        ErrorResponse error = new ErrorResponse(failure.code(), failure.message());
        ResponseFrame response = ResponseFrame.error("auth", error);
        connection.sendFrame(response);
    }
}
```

## HTTP 握手认证流程

### 成功流程

```
客户端                           DemoHttpHandler             FrameHandler
  │                                   │                        │
  │  HTTP GET /ws                │                        │
  │  Authorization: Bearer <token>│                        │
  │  Sec-WebSocket-Key: ...        │                        │
  │  ────────────────────────────────>│                        │
  │                                   │                        │
  │          验证 token          │                        │
  │          (时间安全比较)      │                        │
  │                                   │                        │
  │     ✓ 认证成功             │                        │
  │                                   │                        │
  │  HTTP 101                     │                        │
  │  Upgrade: websocket          │                        │
  │  Sec-WebSocket-Accept: ...    │                        │
  │<───────────────────────────────────│                        │
  │                                   │                        │
  │                                   │  WebSocket 帧           │
  │  ─────────────────────────────────────────────────────────────────>│
  │                                   │                        │
  │                                   │           ✓ 传递给 WebSocketHandler
  │                                   │                        │
```

### 失败流程

```
客户端                           DemoHttpHandler
  │                                   │
  │  HTTP GET /ws                │
  │  Authorization: invalid    │
  │  Sec-WebSocket-Key: ...        │
  │  ────────────────────────────────>│
  │                                   │
  │          验证 token          │
  │          (时间安全比较)      │
  │                                   │
  │     ✗ 认证失败             │
  │                                   │
  │  HTTP 401 Unauthorized       │
  │  Content-Type: application/json │
  │  Connection: close          │
  │  {                           │
  │    "type": "error",         │
  │    "error": {               │
  │      "code": "INVALID_TOKEN",│
  │      "message": "Invalid authentication token"
  │    }                          │
  │  }                           │
  │<───────────────────────────────────│
  │                                   │
  │     连接立即关闭           │
  │     （不升级到 WebSocket）   │
```

## 认证错误码规范

| 错误码 | 说明 | HTTP 状态码 |
|-------|------|-------------|
| `UNAUTHORIZED` | 需要认证但未提供 | 401 |
| `INVALID_TOKEN` | Token 不匹配 | 401 |
| `AUTH_REQUIRED` | 配置为 token 模式但未提供 token | 401 |
| `INTERNAL_ERROR` | 认证服务内部错误 | 500 |

## Demo 验证方案

### 方式 1: Token 模式验证

```javascript
// 正确的 token 连接
const ws = new WebSocket('ws://localhost:18789/ws');

// 方式 1: 使用 Authorization 头
// 生成 token（需要从配置获取）
const token = 'demo-token-12345';

ws.onopen = () => {
    console.log('Connected with auth header');
};
```

### 方式 2: None 模式验证

```javascript
// none 模式：不需要 token，任何 Authorization 头都会被忽略
const ws = new WebSocket('ws://localhost:18789/ws');

ws.onopen = () => {
    console.log('Connected (none mode)');
};

ws.onerror = (error) => {
    console.error('Connection error:', error);
};
```

### 方式 3: 测试认证失败

```javascript
// 测试无效 token
const ws = new WebSocket('ws://localhost:18789/ws');

// 在 HTTP 握手阶段无法自定义请求头
// 实际测试需要：
// 1. 修改服务器配置为 token 模式
// 2. 提供错误或空 token
// 3. 查看是否收到 HTTP 401 响应
```

## 配置文件

```yaml
# config.yaml
gateway:
  port: 18789
  websocketPath: /ws

  # 认证配置
  auth:
    mode: token              # token | none
    token: demo-token-12345  # token 模式时的共享令牌
```

## 实现步骤

### 步骤 1: 创建认证相关类
- [ ] `AuthMode.java` - 认证模式枚举
- [ ] `AuthResult.java` - 认证结果（sealed interface）
- [ ] `AuthService.java` - 认证服务核心逻辑

### 步骤 2: 集成到现有架构
- [ ] 修改 `WebSocketServer.java` - 添加 AuthService
- [ ] 修改 `DemoHttpHandler.java` - 实现握手阶段认证
- [ ] 修改 `FrameHandler.java` - 支持后续请求认证

### 步骤 3: 错误响应格式
- [ ] 统一的错误响应 JSON 格式
- [ ] HTTP 401 Unauthorized 状态码
- [ ] Connection: close 强制关闭

### 步骤 4: 测试和验证
- [ ] Token 模式正确连接测试
- [ ] Token 模式错误连接测试
- [ ] None 模式连接测试
- [ ] 查看服务器日志验证认证流程

## 验证清单

完成模块 2 后，您应该能够：

- [ ] 配置认证模式为 `none`，任何连接都能成功
- [ ] 配置认证模式为 `token`，提供正确 token 时连接成功
- [ ] 配置认证模式为 `token`，提供错误 token 时收到 HTTP 401
- [ ] 配置认证模式为 `token`，不提供 token 时收到 HTTP 401
- [ ] 认证失败的连接不会被升级到 WebSocket
- [ ] 理解时间安全比较的作用（防时序攻击）
- [ ] 理解 HTTP 握手阶段与 WebSocket 帧阶段的区别

## 学习要点总结

### 核心概念

1. **WebSocket 握手阶段**
   - HTTP Upgrade 机制
   - Sec-WebSocket-Key/Accept 计算
   - 101 状态码表示成功升级

2. **认证时机**
   - 在 HTTP 握手阶段验证（升级之前）
   - 失败返回 HTTP 错误，不建立 WebSocket 连接
   - 成功后可以在连接元数据中保存认证状态

3. **时间安全比较**
   - 防止通过响应时间推测 token 是否正确
   - 恒定时间算法，无论匹配与否

4. **HTTP 状态码**
   - 200 OK - 返回 Demo 页面
   - 101 Switching Protocols - WebSocket 升级成功
   - 401 Unauthorized - 认证失败
   - 500 Internal Server Error - 服务器内部错误

## 下一步

模块 3: 会话管理层（Session Management Layer）
