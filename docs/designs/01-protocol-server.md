# 模块 1: 协议层 + 基础服务器

## 目标

建立 WebSocket 通信的基础框架，实现基本的客户端-服务器通信能力。

**核心能力**：
- WebSocket 服务器启动和监听
- 帧的序列化/反序列化
- 简单的请求-响应模式
- 心跳保活机制
- 连接元数据管理

## 学习要点

### 1. WebSocket 协议基础
- WebSocket 是什么？为什么用它？
- HTTP 升级到 WebSocket 的过程
- 帧的概念和格式

### 2. 协议设计原则
- 请求帧 (Request Frame) - 客户端向服务器发起操作
- 响应帧 (Response Frame) - 服务器返回结果
- 事件帧 (Event Frame) - 服务器主动推送消息

### 3. Netty 框架
- EventLoop 模型 - I/O 多路复用
- Channel 和 Pipeline - 数据处理链
- Handler 职责分离 - 编解码、业务逻辑

### 4. 连接生命周期
- 握手阶段 - HTTP Upgrade
- 交互阶段 - 帧的收发
- 关闭阶段 - 优雅断开

## 协议帧定义

### 1. Request Frame（请求帧）

客户端向服务器发起操作时使用。

```json
{
  "type": "req",
  "id": "unique-request-id",
  "method": "connect",
  "params": {
    "minProtocol": 1,
    "maxProtocol": 1,
    "client": {
      "id": "demo-client",
      "version": "0.1.0",
      "platform": "java"
    }
  }
}
```

**字段说明**：
- `type`: 固定值 `"req"`，表示请求
- `id`: 请求唯一标识，用于匹配响应
- `method`: 调用的方法名（如 `"connect"`, `"ping"`, `"info"`）
- `params`: 方法参数，JSON 对象

### 2. Response Frame（响应帧）

服务器响应客户端请求时使用。

```json
{
  "type": "res",
  "id": "unique-request-id",
  "result": {
    "protocol": 1,
    "serverId": "demo-server",
    "capabilities": ["ping", "info"]
  }
}
```

**成功响应**：
- `type`: 固定值 `"res"`
- `id`: 对应请求的 id
- `result`: 返回结果数据

**错误响应**：
```json
{
  "type": "res",
  "id": "unique-request-id",
  "error": {
    "code": "INVALID_PARAMS",
    "message": "Invalid connection parameters"
  }
}
```

### 3. Event Frame（事件帧）

服务器主动推送消息时使用。

```json
{
  "type": "evt",
  "event": "connected",
  "data": {
    "serverTime": 1705804800000
  }
}
```

**字段说明**：
- `type`: 固定值 `"evt"`
- `event`: 事件类型（如 `"connected"`, `"disconnected"`, `"heartbeat"`）
- `data`: 事件数据

## 核心类设计

### 1. WebSocketServer

```java
/**
 * Netty WebSocket 服务器
 *
 * 职责：
 * 1. 启动和关闭服务器
 * 2. 监听指定端口
 * 3. 管理 NioEventLoopGroup 线程
 * 4. 配置 ServerBootstrap
 */
public class WebSocketServer {
    private final int port;
    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private Channel serverChannel;

    public void start() throws Exception;
    public void stop();
    public boolean isRunning();
}
```

### 2. WebSocketConnection

```java
/**
 * WebSocket 连接管理
 *
 * 职责：
 * 1. 封装 Netty Channel
 * 2. 管理连接元数据
 * 3. 发送帧
 * 4. 处理连接状态
 */
public class WebSocketConnection {
    private final Channel channel;
    private final Map<String, Object> metadata;
    private final LocalDateTime connectedAt;

    public void sendFrame(Frame frame);
    public void close();
    public String getConnectionId();
    public Map<String, Object> getMetadata();
}
```

### 3. Frame（帧接口）

```java
/**
 * 帧接口
 */
public interface Frame {
    String getType();
    String toJson();
}
```

### 4. RequestFrame

```java
/**
 * 请求帧
 */
public record RequestFrame(
    String type,      // "req"
    String id,        // 请求唯一ID
    String method,    // 方法名
    Map<String, Object> params  // 参数
) implements Frame {
}
```

### 5. ResponseFrame

```java
/**
 * 响应帧
 */
public record ResponseFrame(
    String type,      // "res"
    String id,        // 对应请求的ID
    Object result,    // 成功结果
    ErrorInfo error   // 错误信息（可选）
) implements Frame {
}

public record ErrorInfo(
    String code,
    String message
) {}
```

### 6. EventFrame

```java
/**
 * 事件帧
 */
public record EventFrame(
    String type,              // "evt"
    String event,             // 事件类型
    Map<String, Object> data  // 事件数据
) implements Frame {
}
```

## Netty Pipeline 配置

```
Client                                              Server
  │                                                   │
  │  1. HTTP Upgrade Request                          │
  │ ─────────────────────────────────────────────────> │
  │                                                   │
  │                                    ┌──────────────┐
  │                                    │HttpRequestHandler│
  │                                    └──────────────┘
  │                                    ┌──────────────┐
  │                                    │HttpServerCodec│
  │                                    └──────────────┘
  │                                    ┌──────────────┐
  │                                    │HttpObjectAggregator│
  │                                    └──────────────┘
  │                                    ┌──────────────┐
  │                                    │WebSocketServerProtocolHandler│
  │                                    └──────────────┘
  │                                    ┌──────────────┐
  │                                    │FrameCodec    │
  │                                    └──────────────┘
  │                                    ┌──────────────┐
  │                                    │FrameHandler  │
  │                                    └──────────────┘
  │                                                   │
  │  2. HTTP Upgrade Response                         │
  │ <───────────────────────────────────────────────── │
  │                                                   │
  │  3. WebSocket Frame (text)                        │
  │ ─────────────────────────────────────────────────> │
  │                                                   │
  │  4. WebSocket Frame (text)                        │
  │ <───────────────────────────────────────────────── │
  │                                                   │
```

**Pipeline Handler 详解**：

1. **HttpRequestHandler** - 处理 HTTP 请求，返回 demo 页面
2. **HttpServerCodec** - HTTP 编解码
3. **HttpObjectAggregator** - HTTP 消息聚合
4. **WebSocketServerProtocolHandler** - WebSocket 协议升级
5. **FrameCodec** - 自定义帧编解码（JSON ↔ Frame 对象）
6. **FrameHandler** - 帧业务处理

## 连接生命周期流程

### 1. 握手阶段

```
Client                          Server
  │                                │
  │ HTTP GET /ws                   │
  │ Upgrade: websocket             │
  │ Connection: Upgrade            │
  │ Sec-WebSocket-Key: ...         │
  │───────────────────────────────>│
  │                                │
  │ HTTP 101 Switching Protocols   │
  │ Upgrade: websocket             │
  │ Sec-WebSocket-Accept: ...      │
  │<───────────────────────────────│
  │                                │
```

### 2. 交互阶段

```
Client                          Server
  │                                │
  │ RequestFrame{type:"req",...}   │
  │───────────────────────────────>│
  │                                │
  │                                │ [处理请求]
  │                                │
  │ ResponseFrame{type:"res",...}  │
  │<───────────────────────────────│
  │                                │
  │ EventFrame{type:"evt",...}     │
  │<───────────────────────────────│
  │                                │
```

### 3. 心跳机制

```
每 30 秒：
Client                          Server
  │                                │
  │ ping (WebSocket ping frame)    │
  │───────────────────────────────>│
  │ pong (WebSocket pong frame)    │
  │<───────────────────────────────│
  │                                │
```

## Demo 验证方案

### 方式 1: Java 客户端

```java
// WebSocketClientDemo.java
public class WebSocketClientDemo {
    public static void main(String[] args) {
        // 1. 创建客户端
        WebSocketClient client = new WebSocketClient("ws://localhost:18789");

        // 2. 设置帧监听器
        client.onFrame(ResponseFrame.class, frame -> {
            System.out.println("收到响应: " + frame.result());
        });

        client.onFrame(EventFrame.class, frame -> {
            System.out.println("收到事件: " + frame.event());
        });

        // 3. 连接
        client.connect();

        // 4. 发送请求
        RequestFrame request = new RequestFrame(
            "req",
            UUID.randomUUID().toString(),
            "info",
            Map.of()
        );
        client.sendFrame(request);

        // 5. 等待用户输入后关闭
        System.in.read();
        client.close();
    }
}
```

### 方式 2: 浏览器控制台

```html
<!-- demo/index.html -->
<!DOCTYPE html>
<html>
<head>
    <title>OpenClaw Demo - 模块1</title>
    <style>
        body { font-family: monospace; padding: 20px; }
        #output { margin-top: 20px; border: 1px solid #ccc; padding: 10px; height: 400px; overflow-y: scroll; }
        .req { color: blue; }
        .res { color: green; }
        .evt { color: purple; }
    </style>
</head>
<body>
    <h2>OpenClaw WebSocket Demo - 模块1: 协议层 + 基础服务器</h2>

    <div>
        <label>方法：</label>
        <select id="method">
            <option value="info">info</option>
            <option value="ping">ping</option>
            <option value="connect">connect</option>
        </select>
    </div>

    <div style="margin: 10px 0;">
        <label>参数 (JSON)：</label>
        <input type="text" id="params" value='{}' style="width: 300px;">
        <button onclick="sendRequest()">发送请求</button>
        <button onclick="disconnect()">断开连接</button>
    </div>

    <div id="output"></div>

    <script>
        let ws = null;

        function connect() {
            ws = new WebSocket('ws://localhost:18789/ws');

            ws.onopen = () => {
                log('连接成功', 'evt');
            };

            ws.onmessage = (event) => {
                const frame = JSON.parse(event.data);
                if (frame.type === 'res') {
                    log('响应: ' + JSON.stringify(frame), 'res');
                } else if (frame.type === 'evt') {
                    log('事件: ' + JSON.stringify(frame), 'evt');
                }
            };

            ws.onclose = () => {
                log('连接关闭', 'evt');
            };

            ws.onerror = (error) => {
                log('错误: ' + error, 'res');
            };
        }

        function sendRequest() {
            const method = document.getElementById('method').value;
            const params = JSON.parse(document.getElementById('params').value);

            const frame = {
                type: 'req',
                id: Date.now().toString(),
                method: method,
                params: params
            };

            log('请求: ' + JSON.stringify(frame), 'req');
            ws.send(JSON.stringify(frame));
        }

        function disconnect() {
            ws.close();
        }

        function log(message, type) {
            const output = document.getElementById('output');
            const div = document.createElement('div');
            div.className = type;
            div.textContent = new Date().toLocaleTimeString() + ' ' + message;
            output.appendChild(div);
            output.scrollTop = output.scrollHeight;
        }

        // 自动连接
        connect();
    </script>
</body>
</html>
```

## 实现步骤

### 步骤 1: 创建项目结构

```
openclaw-java-demo/
├── pom.xml
└── src/main/java/com/openclaw/
    ├── core/protocol/
    │   ├── Frame.java                 # 帧接口
    │   ├── RequestFrame.java         # 请求帧
    │   ├── ResponseFrame.java        # 响应帧
    │   ├── EventFrame.java           # 事件帧
    │   └── ErrorResponse.java        # 错误信息
    ├── gateway/server/
    │   ├── WebSocketServer.java      # 服务器
    │   ├── WebSocketConnection.java  # 连接管理
    │   ├── FrameCodec.java          # 帧编解码
    │   ├── FrameHandler.java        # 帧处理
    │   └── DemoHttpHandler.java     # Demo 页面
    ├── demo/
    │   └── WebSocketClientDemo.java  # 客户端 Demo
    └── Main.java                    # 主入口
```

### 步骤 2: 实现 Frame 类

### 步骤 3: 实现 FrameCodec

### 步骤 4: 实现 FrameHandler

### 步骤 5: 实现 WebSocketServer

### 步骤 6: 实现 WebSocketConnection

### 步骤 7: 创建 Demo 页面和客户端

### 步骤 8: 测试和验证

## 验证清单

完成模块 1 后，您应该能够：

- [ ] 启动 WebSocket 服务器，监听 18789 端口
- [ ] 使用浏览器访问 `http://localhost:18789/demo` 看到 Demo 页面
- [ ] 在 Demo 页面发送 "info" 请求并收到响应
- [ ] 在 Demo 页面发送 "ping" 请求并收到响应
- [ ] 运行 Java 客户端 Demo，连接并发送请求
- [ ] 观察服务器日志，理解帧的处理流程
- [ ] 理解 Netty Pipeline 中各个 Handler 的作用

## 扩展思考

1. 如果客户端发送了不合法的 JSON 怎么处理？
2. 如何实现请求超时机制？
3. 如何支持多个客户端同时连接？
4. 如何记录每个连接的请求和响应日志？
