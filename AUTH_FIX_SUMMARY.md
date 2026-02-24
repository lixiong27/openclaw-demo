# 认证系统修复总结

## 问题描述

在添加认证系统后，原有的 `info` 和 `ping` 请求无法正常工作。错误原因：

### 问题根因

在 `FrameHandler.channelRead0()` 方法中（第91行），每次收到请求帧都会执行：

```java
AuthResult result = authService.authenticate(null); // token 模式下需要提供 token
```

这导致：

1. **Token 模式下**：每次请求都传 `null`，`validateToken(null)` 返回错误 `AUTH_REQUIRED`
2. **None 模式下**：虽然会成功，但每次请求都进行不必要的认证检查

## 修复方案

### 1. 修改 FrameHandler 认证逻辑

**原代码：**
```java
@Override
protected void channelRead0(ChannelHandlerContext ctx, Frame frame) {
    if (frame instanceof RequestFrame request) {
        // 处理请求帧，需要进行认证检查
        AuthResult result = authService.authenticate(null); // token 模式下需要提供 token

        if (result instanceof AuthResult.Success) {
            handleRequest(ctx, request);
        } else {
            sendAuthErrorResponse(ctx, (AuthResult.Failure) result);
        }
    }
}
```

**修复后：**
```java
@Override
protected void channelRead0(ChannelHandlerContext ctx, Frame frame) {
    if (frame instanceof RequestFrame request) {
        // 处理请求帧
        handleRequest(ctx, request);
    }
}
```

### 2. 添加智能认证检查

在 `handleRequest` 方法中添加认证状态检查：

```java
/**
 * 处理请求帧
 */
private void handleRequest(ChannelHandlerContext ctx, RequestFrame request) {
    logger.info("Handling request: method={}, id={}", request.method(), request.id());

    // 检查连接是否已认证
    if (!isConnectionAuthenticated()) {
        logger.warn("Unauthorized request: method={}, id={}", request.method(), request.id());
        ResponseFrame response = ResponseFrame.error(request.id(),
            new ErrorResponse(AuthService.Errors.UNAUTHORIZED, "Connection not authenticated"));
        sendResponse(response);
        return;
    }

    try {
        ResponseFrame response = switch (request.method()) {
            case "ping" -> handlePing(request);
            case "info" -> handleInfo(request);
            case "connect" -> handleConnect(request);
            default -> ResponseFrame.error(request.id(),
                ErrorResponse.methodNotFound(request.method()));
        };

        sendResponse(response);
    } catch (Exception e) {
        logger.error("Error handling request: method={}", request.method(), e);
        ResponseFrame errorResponse = ResponseFrame.error(request.id(),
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
```

### 3. 保持 HTTP 握手认证逻辑

`DemoHttpHandler` 的认证逻辑保持不变：

- 在 WebSocket 握手阶段进行认证
- 认证成功后将状态保存到 Channel 属性
- 通过 `FrameHandler` 继承连接状态

## 修复效果

### 修复前的问题

1. **Token 模式**：
   - 客户端连接成功后，任何请求都返回 `AUTH_REQUIRED` 错误
   - `info` 和 `ping` 请求无法使用

2. **None 模式**：
   - 虽然能工作，但每次请求都进行不必要的认证检查
   - 代码逻辑不够清晰

### 修复后的效果

1. **Token 模式**：
   - 客户端必须在 HTTP 握手阶段提供正确 token
   - 握手成功后的所有请求（包括 info、ping、connect）都能正常工作
   - 未认证的连接无法发送任何请求

2. **None 模式**：
   - 任何连接都可以直接使用所有功能
   - 跳过不必要的认证检查
   - 性能更优

## 技术要点

### 1. 认证时机

- **HTTP 握手阶段**：验证 token，决定是否升级到 WebSocket
- **WebSocket 帧阶段**：检查连接是否已认证，处理具体业务请求

### 2. 状态传递

```java
// DemoHttpHandler 中保存认证状态
ctx.channel().attr(AttributeKey.<Boolean>valueOf(AUTHENTICATED_ATTR)).set(true);
ctx.channel().attr(AttributeKey.<Long>valueOf(AUTH_TIME_ATTR)).set(System.currentTimeMillis());

// FrameHandler 中读取认证状态
Boolean authenticated = ctx.channel().attr(AttributeKey.<Boolean>valueOf(AUTHENTICATED_ATTR)).get();
```

### 3. 安全考虑

- Token 模式下，必须先通过 HTTP 认证才能建立 WebSocket 连接
- WebSocket 帧阶段的请求不再重复检查 token，避免性能损耗
- 保持了时序攻击防护（时间安全比较）

## 测试验证

创建了测试文件：
- `AuthServiceTest.java` - 认证服务单元测试
- `FrameHandlerAuthTest.java` - 认证集成测试
- `VerifyAuthFix.java` - 验证修复效果的演示程序
- `test-auth.sh` - 自动化测试脚本

## 总结

修复后的认证系统遵循了 WebSocket 协议的最佳实践：

1. **认证在握手阶段完成** - 不重复验证已建立的连接
2. **区分认证模式和业务请求** - 避免过度验证
3. **保持向后兼容** - info 和 ping 请求恢复正常
4. **性能优化** - none 模式跳过不必要的检查
5. **安全可靠** - token 模式确保安全连接

这个修复确保了认证系统不会影响原有的核心功能。