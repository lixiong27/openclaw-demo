# 模块3: Session Management Layer

## 概述

实现会话数据管理系统，提供会话的创建、查询、更新和删除功能，支持会话分类和消息历史记录。

## 目标

1. 实现 Session 数据模型
2. 实现 Session 存储和检索
3. 提供 Session CRUD 操作 API
4. 支持 Transcript 消息历史（灵活配置）
5. 支持会话分类（direct/group/unknown）
6. 支持混合模式（认证用户会话 + 匿名会话）

## 架构设计

```
com.openclaw.gateway.session/
├── SessionEntry.java          # 会话条目数据模型
├── SessionStore.java          # 会话存储接口
├── InMemorySessionStore.java  # 内存存储实现
├── SessionManager.java        # 会话管理器
├── SessionType.java           # 会话类型枚举
└── TranscriptEntry.java        # 消息历史条目

com.openclaw.demo/
└── SessionDemo.java           # 会话管理 Demo
```

## 核心数据模型

### SessionEntry

会话条目包含以下字段：

| 字段 | 类型 | 说明 |
|------|------|------|
| id | String | UUID 生成，防止猜测 |
| type | SessionType | DIRECT/GROUP/UNKNOWN |
| name | String | 会话名称（可选） |
| participants | List<String> | 参与者列表 |
| userId | String | 可选，关联认证用户（混合模式） |
| metadata | Map<String, Object> | 扩展元数据 |
| createdAt | Instant | 创建时间 |
| updatedAt | Instant | 更新时间 |
| expiresAt | Instant | 过期时间（可选，null = 永久） |
| transcript | List<TranscriptEntry> | 消息历史 |

**混合模式支持**：
- `userId` 不为 null：认证用户会话（持久化）
- `userId` 为 null：匿名会话（临时）

### TranscriptEntry

消息历史条目包含以下字段：

| 字段 | 类型 | 说明 |
|------|------|------|
| id | String | UUID |
| role | String | user/assistant/system |
| content | String | 消息内容 |
| metadata | Map<String, Object> | 可选元数据 |
| timestamp | Instant | 时间戳 |

### SessionType

| 枚举值 | 说明 |
|--------|------|
| DIRECT | 1对1直连会话 |
| GROUP | 群组会话 |
| UNKNOWN | 未知类型 |

## 存储层设计

### SessionStore 接口

定义标准 CRUD 操作：

| 方法 | 说明 |
|------|------|
| create() | 创建会话 |
| findById() | ID 查询 |
| findAll() | 查询所有会话 |
| findByType() | 按类型查询 |
| update() | 更新会话 |
| delete() | 删除会话 |
| addTranscriptEntry() | 添加消息历史 |
| getTranscript() | 获取消息历史 |
| clearTranscript() | 清空消息历史 |

### InMemorySessionStore 实现特性

- 使用 `ConcurrentHashMap` 保证线程安全
- 使用 `CopyOnWriteArrayList` 实现消息历史读写分离

**灵活配置支持**：

| 配置项 | 类型 | 说明 |
|--------|------|------|
| transcriptLimit | Integer/Null | Null = 全量保存，正数 = 限制条数 |
| sessionTtlMs | Long/Null | Null = 永久会话，正数 = TTL毫秒 |

**使用示例**：
```java
// 全量保存 + 永久会话
new InMemorySessionStore(null, null)

// 限制100条 + 1小时过期
new InMemorySessionStore(100, 3600000L)
```

## 管理器设计

### SessionManager

提供高层 API 和业务逻辑：

| 方法 | 说明 |
|------|------|
| createSession() | 通用创建方法，支持自动 TTL |
| createDirectSession() | 便捷方法：创建直连会话 |
| createGroupSession() | 便捷方法：创建群组会话 |
| sendMessage() | 发送消息并记录历史 |
| getSessionSummary() | 获取会话摘要 |
| cleanupExpiredSessions() | 清理过期会话 |

**业务逻辑**：
- `userId` 为 null 时表示匿名会话
- `defaultSessionTtlMs` 可配置，覆盖 store 的 TTL 设置

## WebSocket API 集成

### FrameHandler 扩展

在现有的 FrameHandler 中添加 session 方法处理：

| 方法 | 描述 |
|------|------|
| session.create | 创建会话 |
| session.list | 查询会话列表（支持按类型过滤） |
| session.get | 获取单个会话详情 |
| session.message | 发送消息并记录历史 |
| session.delete | 删除会话 |
| session.transcript | 获取消息历史 |

### 用户 ID 获取机制（混合模式）

从 WebSocketConnection 的 AuthResult 中获取 userId：
- 认证用户：返回实际用户 ID
- 匿名用户：返回 null

## API 方法设计

### session.create

**请求**：
```json
{
  "type": "req",
  "method": "session.create",
  "params": {
    "type": "direct",
    "name": "Chat Session",
    "participants": ["user1", "user2"]
  }
}
```

**响应**：
```json
{
  "type": "res",
  "id": "req_001",
  "result": {
    "id": "sess_abc123",
    "type": "direct",
    "participants": ["user1", "user2"],
    "createdAt": "2026-02-24T10:00:00Z"
  }
}
```

### session.list

**请求**：
```json
{
  "type": "req",
  "method": "session.list",
  "params": {
    "type": "direct"
  }
}
```

**响应**：
```json
{
  "type": "res",
  "id": "req_002",
  "result": [
    {
      "id": "sess_abc123",
      "type": "direct",
      "name": "Chat Session",
      "participants": ["user1", "user2"]
    }
  ]
}
```

### session.message

**请求**：
```json
{
  "type": "req",
  "method": "session.message",
  "params": {
    "sessionId": "sess_abc123",
    "role": "user",
    "content": "Hello!"
  }
}
```

**响应**：
```json
{
  "type": "res",
  "id": "req_003",
  "result": {
    "messageId": "msg_xyz789",
    "timestamp": "2026-02-24T10:01:00Z"
  }
}
```

## 数据流程

```
Client WebSocket
       ↓
   RequestFrame (session.create)
       ↓
  FrameHandler
       ↓
  SessionManager.createSession()
       ↓
  InMemorySessionStore.create()
       ↓
  ResponseFrame (返回 session)
       ↓
Client receives response
```

## 集成点

### 与模块2（认证层）集成

- 从 WebSocketConnection 的 AuthResult 获取 userId
- 认证用户：创建持久化会话
- 匿名用户：创建临时会话

### 与模块1（协议层）集成

- 扩展 FrameHandler，添加 session 相关方法处理
- 使用 RequestFrame/ResponseFrame 传输会话数据

## Demo 验证

### SessionDemo 交互界面

提供命令行交互界面，包含以下功能：

| 选项 | 功能 |
|------|------|
| 1 | 创建会话 |
| 2 | 列出会话 |
| 3 | 发送消息 |
| 4 | 查看消息历史 |
| 5 | 删除会话 |
| 6 | 清理过期会话 |
| 0 | 退出 |

### 运行方式

```bash
java -cp target/openclaw-java-demo-0.1.0-SNAPSHOT-jar-with-dependencies.jar \
     com.openclaw.demo.SessionDemo
```

## 测试策略

### 单元测试

| 测试类 | 测试内容 |
|--------|----------|
| SessionEntryTest | 数据模型测试 |
| SessionTypeTest | 枚举测试 |
| TranscriptEntryTest | 消息条目测试 |

### 集成测试

| 测试类 | 测试内容 |
|--------|----------|
| SessionStoreTest | CRUD 操作、消息限制、TTL过期 |
| SessionManagerTest | 业务逻辑、混合模式 |

### API 测试

| 测试类 | 测试内容 |
|--------|----------|
| SessionApiTest | WebSocket API 端到端测试 |

### 关键测试场景

1. 消息历史限制：验证超过限制时自动移除最旧消息
2. TTL 过期：验证过期会话自动清理
3. 混合模式：验证认证和匿名会话同时工作
4. 并发创建/更新：线程安全性验证

## 扩展性考虑

### 未来可扩展功能

1. **持久化存储**
   - 支持数据库存储（PostgreSQL/MySQL）
   - 支持 Redis 缓存

2. **会话搜索**
   - 按名称搜索
   - 按参与者搜索
   - 按时间范围搜索

3. **会话权限**
   - 会话访问控制
   - 会话成员权限管理

4. **会话统计**
   - 消息计数
   - 活跃度分析
   - 参与者统计

## 性能考虑

- 使用 ConcurrentHashMap 实现线程安全
- 使用 CopyOnWriteArrayList 实现消息历史读写分离
- 消息历史可配置最大长度，防止内存溢出
- 支持 TTL（过期时间）自动清理

## 安全考虑

- 会话 ID 使用 UUID 防止猜测
- 参与者验证
- 消息历史访问权限检查
- 用户 ID 与会话关联验证

## 实现计划

### 阶段1：基础模型
- SessionEntry
- SessionType
- TranscriptEntry

### 阶段2：存储层
- SessionStore 接口
- InMemorySessionStore 实现（支持灵活配置）

### 阶段3：管理器
- SessionManager 实现
- 混合模式支持

### 阶段4：API 集成
- FrameHandler 扩展
- WebSocket API 实现

### 阶段5：Demo 和测试
- SessionDemo 实现
- 单元测试
- 集成测试

## 依赖

- 无外部依赖（纯 Java 实现）
- Jackson 用于 JSON 序列化
- SLF4J 用于日志
