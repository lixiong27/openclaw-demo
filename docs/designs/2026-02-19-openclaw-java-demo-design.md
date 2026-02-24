# OpenClaw Java Demo 设计方案

## 概述

基于 OpenClaw 主项目的架构设计，重新实现 Java 版本的核心功能。采用渐进式实现策略，每个模块提供独立的 Demo 验证接口和文档。

## 项目架构

```
openclaw-java-demo/
├── pom.xml                                    # Maven 配置
├── docs/                                     # 模块文档
│   ├── 01-protocol.md                        # 协议层设计文档
│   ├── 02-server.md                          # 服务器层设计文档
│   ├── 03-auth.md                            # 认证层设计文档
│   ├── 04-session.md                         # 会话层设计文档
│   ├── 05-routing.md                         # 路由层设计文档
│   ├── 06-channels.md                        # 渠道层设计文档
│   ├── 07-tools.md                           # 工具层设计文档
│   └── 08-events.md                          # 事件层设计文档
└── src/main/java/com/openclaw/
    ├── core/
    │   ├── types/                           # 核心数据类型
    │   ├── events/                          # 事件系统
    │   └── protocol/                        # WebSocket 协议定义
    ├── gateway/
    │   ├── server/                          # WebSocket 服务器
    │   ├── auth/                            # 认证服务
    │   ├── session/                         # 会话管理
    │   ├── config/                          # 配置管理
    │   └── hooks/                           # Hooks 实现
    ├── routing/                             # 路由引擎
    ├── channels/                            # 渠道适配器
    ├── tools/                               # 工具机制
    ├── demo/                                # Demo 和测试
    │   ├── client/                          # WebSocket 客户端 Demo
    │   └── web/                             # Web 控制台 Demo
    └── Main.java                            # 主入口
```

## 技术栈

| 技术组件 | 版本 | 用途 |
|---------|------|------|
| Java | 17 | 核心语言 |
| Maven | 3.x | 构建工具 |
| Netty | 4.1.107.Final | WebSocket 服务器 |
| Jackson | 2.16.1 | JSON 序列化 |
| SLF4J | 2.0.13 | 日志接口 |
| Logback | 1.5.0 | 日志实现 |

## 模块实现顺序

```
┌─────────────────────────────────────────────────────────────┐
│  模块1: Protocol Layer + Basic Server                       │
│  - 协议帧定义 (RequestFrame, ResponseFrame, EventFrame)    │
│  - WebSocket 服务器基础框架 (Netty)                         │
│  - 连接生命周期管理                                          │
│  - Demo: 简单 WebSocket 连接测试                             │
└─────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────┐
│  模块2: Authentication Layer                               │
│  - token 认证模式                                           │
│  - none 认证模式                                            │
│  - 认证流程集成到服务器                                      │
│  - Demo: 不同认证模式连接测试                                │
└─────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────┐
│  模块3: Session Management Layer                           │
│  - Session 数据模型                                          │
│  - Session 存储和检索                                        │
│  - Session CRUD 操作                                         │
│  - Demo: Session 创建和查询 API                              │
└─────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────┐
│  模块4: Event System                                        │
│  - EventBus 实现 (观察者模式)                                │
│  - 事件处理器接口                                            │
│  - 事件发布/订阅机制                                         │
│  - Demo: 事件监听和发布演示                                  │
└─────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────┐
│  模块5: Routing Layer                                       │
│  - Session Key 生成器                                        │
│  - Binding 规则匹配                                          │
│  - 路由解析器                                                │
│  - Demo: 路由匹配和解析演示                                  │
└─────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────┐
│  模块6: Channels Layer (WebChat only)                       │
│  - Channel 接口和基类                                        │
│  - ChannelRegistry 注册表                                    │
│  - WebChat 渠道实现                                          │
│  - Demo: 消息发送和接收                                      │
└─────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────┐
│  模块7: Tools Layer                                         │
│  - Tool 接口定义                                             │
│  - ToolRegistry 注册表                                       │
│  - 内置工具实现                                              │
│  - Demo: 工具执行演示                                        │
└─────────────────────────────────────────────────────────────┘
                              ↓
┌─────────────────────────────────────────────────────────────┐
│  模块8: Integration & Demo UI                               │
│  - 完整集成测试                                              │
│  - Web 控制台界面                                            │
│  - WebSocket 客户端 CLI                                      │
│  - 使用文档和示例                                            │
└─────────────────────────────────────────────────────────────┘
```

## 模块详细设计

### 模块 1: Protocol Layer + Basic Server

**目标**: 建立基础的 WebSocket 通信框架

**核心类**:
- `WebSocketServer` - Netty WebSocket 服务器
- `WebSocketConnection` - 连接管理
- `RequestFrame` - 请求帧
- `ResponseFrame` - 响应帧
- `EventFrame` - 事件帧
- `ConnectParams` - 连接参数
- `HelloOk` - Hello 响应

**关键功能**:
1. WebSocket 服务器启动和关闭
2. 帧的序列化/反序列化
3. 心跳机制 (30秒间隔)
4. 连接元数据管理

**Demo 验证**:
- WebSocket 客户端: `java -jar demo.jar --mode connect`
- Web 控制台: 打开浏览器访问 `http://localhost:18789/demo`

### 模块 2: Authentication Layer

**目标**: 实现基础认证功能

**核心类**:
- `AuthService` - 认证服务
- `AuthMode` - 认证模式枚举 (token, none)

**关键功能**:
1. Token 认证验证
2. None 认证模式
3. 时间安全比较 (防时序攻击)
4. 失败计数和阻塞

**Demo 验证**:
- 使用 token 连接: `ws://localhost:18789?token=your_token`
- 使用 none 模式: `ws://localhost:18789?auth=none`

### 模块 3: Session Management Layer

**目标**: 实现会话数据管理

**核心类**:
- `SessionEntry` - 会话条目
- `SessionStore` - 会话存储
- `SessionManager` - 会话管理器

**关键功能**:
1. Session CRUD 操作
2. Session Key 生成和解析
3. Transcript 消息历史
4. 会话分类 (direct/group/unknown)

**Demo 验证**:
- 创建会话 API: `session.create()`
- 查询会话 API: `session.list()`

### 模块 4: Event System

**目标**: 实现事件驱动架构

**核心类**:
- `EventBus` - 事件总线
- `Event` - 事件接口
- `EventHandler` - 事件处理器接口

**关键功能**:
1. 全局事件订阅
2. 类型事件订阅
3. 事件发布
4. 事件处理器注册

**Demo 验证**:
- 监听连接事件: `bus.on(ConnectionEvent.class, handler)`
- 发布自定义事件: `bus.emit(new CustomEvent())`

### 模块 5: Routing Layer

**目标**: 实现消息路由机制

**核心类**:
- `SessionKeyBuilder` - Session Key 生成器
- `Binding` - 绑定规则
- `RouteResolver` - 路由解析器
- `ResolvedRoute` - 路由结果

**关键功能**:
1. Session Key 构建
2. Binding 规则匹配
3. 路由优先级系统
4. Identity Links 支持

**Demo 验证**:
- 路由匹配测试: `resolver.resolve(message)`

### 模块 6: Channels Layer (WebChat)

**目标**: 实现 WebChat 渠道

**核心类**:
- `Channel` - 渠道接口
- `BaseChannel` - 渠道基类
- `ChannelRegistry` - 渠道注册表
- `WebChatChannel` - WebChat 实现

**关键功能**:
1. 消息发送和接收
2. 消息历史支持
3. 批量发送支持
4. 事件监听器模式

**Demo 验证**:
- 发送消息: `channel.sendMessage("Hello!")`
- 接收消息: 监听 `MessageEvent`

### 模块 7: Tools Layer

**目标**: 实现工具机制

**核心类**:
- `Tool` - 工具接口
- `ToolResult` - 工具结果
- `ToolRegistry` - 工具注册表
- `ToolExecutionException` - 工具执行异常

**关键功能**:
1. 工具注册和查找
2. 工具执行
3. 工具搜索和分类
4. 内置工具实现

**内置工具**:
- `ListSessionsTool` - 列出会话
- `SendMessageTool` - 发送消息

**Demo 验证**:
- 执行工具: `registry.executeTool("sessions.list", params)`

### 模块 8: Integration & Demo UI

**目标**: 完整集成和演示界面

**功能**:
1. 所有模块集成测试
2. Web 控制台界面 (HTML/JS)
3. WebSocket 客户端 CLI
4. 使用文档和示例

**Demo 验证**:
- Web 控制台: `http://localhost:18789/demo`
- CLI 客户端: `java -jar demo.jar --interactive`

## Demo 测试方案

### 1. WebSocket 客户端 Demo

```java
// Java 客户端示例
public class WebSocketClientDemo {
    public static void main(String[] args) {
        WebSocketClient client = new WebSocketClient("ws://localhost:18789");

        // 连接
        client.connect(new ConnectParams() {{
            authMode = "token";
            token = "demo_token";
        }});

        // 发送消息
        client.send(new RequestFrame("connect", params));

        // 监听事件
        client.onEvent(ResponseFrame.class, (frame) -> {
            System.out.println("Received: " + frame);
        });
    }
}
```

### 2. Web 控制台 Demo

```html
<!-- demo/index.html -->
<!DOCTYPE html>
<html>
<head>
    <title>OpenClaw Demo</title>
</head>
<body>
    <input id="message" placeholder="Message">
    <button onclick="sendMessage()">Send</button>
    <div id="output"></div>

    <script>
        const ws = new WebSocket('ws://localhost:18789');

        ws.onmessage = (event) => {
            const output = document.getElementById('output');
            output.innerHTML += event.data + '<br>';
        };

        function sendMessage() {
            const msg = document.getElementById('message').value;
            ws.send(JSON.stringify({
                type: 'req',
                method: 'demo.send',
                params: { message: msg }
            }));
        }
    </script>
</body>
</html>
```

## 设计模式应用

| 设计模式 | 应用位置 | 说明 |
|---------|---------|------|
| 单例模式 | EventBus, SessionStore | 全局唯一实例 |
| 观察者模式 | EventBus, Channel | 事件订阅/发布 |
| 发布-订阅模式 | EventBus | 一对多事件分发 |
| 策略模式 | AuthService, Binding | 不同认证/路由策略 |
| 工厂模式 | ChannelRegistry, ToolRegistry | 对象创建 |
| 责任链模式 | RouteResolver | 路由优先级匹配 |
| 装饰器模式 | ToolResult | 结果封装 |
| 命令模式 | Tool | 工具执行接口 |
| 模板方法模式 | BaseChannel | 公共功能骨架 |

## 配置文件

```yaml
# config.yaml
gateway:
  port: 18789
  bindMode: "loopback"
  auth:
    mode: "token"
    token: "demo_token"
  heartbeat:
    interval: 30000

logging:
  level: "DEBUG"
  file: "logs/openclaw.log"
```

## 构建和运行

```bash
# 编译
mvn clean compile

# 打包
mvn clean package

# 运行
java -jar target/openclaw-java-demo-0.1.0-SNAPSHOT.jar

# 运行 Demo 客户端
java -jar target/openclaw-java-demo-0.1.0-SNAPSHOT.jar --demo-client

# 访问 Web 控制台
# 浏览器打开: http://localhost:18789/demo
```

## 测试策略

1. **单元测试**: 每个模块独立测试
2. **集成测试**: 模块间协作测试
3. **Demo 验证**: 每个模块提供 Demo 接口
4. **文档驱动**: 先写文档再实现

## 开发规范

1. 每个模块实现前先写设计文档
2. 提交信息遵循 conventional commits: `<type>: AI <subject>`
3. 每次会话结束后提交一次小步提交
4. 使用英文描述提交标题

## 下一步

开始实现第一个模块: **Protocol Layer + Basic Server**
