# CLAUDE.md

本文件为 Claude Code (claude.ai/code) 在此代码库中工作时提供指导。

## 项目概述

OpenClaw Java Demo 是 OpenClaw 核心架构的 Java 实现，基于 `openclaw-main/` 中的 TypeScript 代码。项目采用渐进式模块化方法，通过8个模块逐步实现核心功能。

**当前实现状态：**
- 模块 1（协议层 + 基础服务器）：已完成
- 模块 2（认证层）：已完成
- 模块 3-8：规划中（参见 `docs/designs/2026-02-19-openclaw-java-demo-design.md`）

## 架构

### 分层设计

```
com.openclaw/
├── core/protocol/          # WebSocket 协议帧 (RequestFrame, ResponseFrame, EventFrame)
├── gateway/
│   ├── server/            # Netty WebSocket 服务器 (WebSocketServer, WebSocketConnection, FrameCodec)
│   └── auth/              # 认证服务 (AuthService, AuthMode, AuthResult)
├── demo/                  # Demo 客户端和测试工具
└── Main.java              # 服务器入口点
```

### 关键设计模式

- **协议模型**：WebSocket 通信的请求-响应-事件帧模型
- **Netty Pipeline**：多阶段处理器链（HTTP 编解码 → WebSocket 升级 → 帧编解码 → 帧处理）
- **认证模式**：两种模式（token/none），使用恒定时间比较防止时序攻击

### 帧类型

- `RequestFrame`：客户端发起操作 (`type: "req"`)
- `ResponseFrame`：服务器返回结果 (`type: "res"`)
- `EventFrame`：服务器推送数据 (`type: "evt"`)

## 构建与运行命令

```bash
# 编译
mvn clean compile

# 打包（创建包含依赖的可执行 JAR）
mvn clean package

# 运行服务器
./run-server.sh
# 或
java -jar target/openclaw-java-demo-0.1.0-SNAPSHOT-jar-with-dependencies.jar [port] [mode] [token]
# 默认：端口 18789，模式 none

# 运行客户端 Demo
./run-client.sh
# 或
java -cp target/openclaw-java-demo-0.1.0-SNAPSHOT-jar-with-dependencies.jar com.openclaw.demo.WebSocketClientDemo
```

## 包声明约定

**重要**：所有 Java 源文件必须使用包 `com.openclaw.*`，不能使用 `main.java.com.openclaw.*`。后者是错误的模式，会导致编译错误。

## 模块进度

参考 `docs/designs/` 中的模块设计文档来实现新功能：

1. **01-protocol-server.md**：协议层和基础 WebSocket 服务器（已完成）
2. **02-auth.md**：认证层（已完成）
3. 其余模块遵循 `2026-02-19-openclaw-java-demo-design.md` 中的设计

## 主要依赖

- Netty 4.1.107.Final - WebSocket 服务器框架
- Jackson 2.16.1 - JSON 序列化
- SLF4J + Logback - 日志
- Java-WebSocket 1.5.4 - 客户端 Demo 实现

## Git规范
- 使用 conventional commits 类型：build、chore、ci、docs、feat、fix、perf、refactor、revert、style、test。
- 提交信息在<type>后面必须以 AI 开头，并跟随类型：
    - 格式：<type>: AI <subject>
    - 示例：feat: AI user login
- 每次对话/会话结束后进行一次提交（小步提交，便于量化）。
- 先 git add 再 git commit，命令分开执行。
