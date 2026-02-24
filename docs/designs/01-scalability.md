# 模块 1: 水平扩展性分析

## 当前实现的扩展能力

### ✅ 垂直扩展（Scale Up）- 支持

**当前配置**：

```java
bossGroup = new NioEventLoopGroup(1);           // 接受新连接
workerGroup = new NioEventLoopGroup();           // 默认 CPU*2 处理 I/O
```

**扩展方式**：
- 增加服务器 CPU/内存
- 增加 `workerGroup` 线程数
- 调整 Netty 参数（如 `SO_BACKLOG`）

**效果**：
- ✅ 单机性能提升
- ✅ 支持更多并发连接
- ✅ 更快处理请求

### ❌ 水平扩展（Scale Out）- 不支持

**当前限制**：

```java
// WebSocketServer.java - 所有连接存储在本地内存
private final Map<String, WebSocketConnection> connections = new ConcurrentHashMap<>();
```

**问题**：
1. **连接隔离**: 每个服务器实例只管理自己的连接
2. **状态不共享**: Session 数据在本地，跨服务器无法访问
3. **消息孤岛**: 服务器 A 无法向服务器 B 的连接发送消息
4. **无法负载均衡**: 同一用户可能连接到不同服务器，状态不一致

```
┌─────────────────────┐      ┌─────────────────────┐
│  Server Instance 1  │      │  Server Instance 2  │
│  Connections: [A,B,C] │     │  Connections: [D,E,F] │
│  Sessions: {A,B,C}  │     │  Sessions: {D,E,F}  │
└─────────────────────┘      └─────────────────────┘
         │                           │
         └────── 无法通信 ─────────────┘
```

## 支持水平扩展的改进方案

### 方案 1: 状态外部化（推荐）

**架构**：

```
                    ┌─────────────────┐
                    │   Load Balancer │
                    │   (Nginx/LB)   │
                    └────────┬────────┘
                             │
              ┌────────────┼────────────┐
              │            │            │
         ┌────▼─────┐   ┌────▼─────┐
         │ Server 1  │   │ Server 2  │
         └────┬─────┘   └────┬─────┘
              │                │
              └───────┬────────┘
                      │
                ┌─────▼─────┐
                │    Redis   │  ← 共享状态存储
                │  Cluster   │
                └────────────┘
```

**改进点**：

1. **连接注册到 Redis**

```java
// 新增: ConnectionRegistry.java
public class ConnectionRegistry {
    private final RedisClient redis;

    public void register(String connectionId, String serverId, String userId) {
        redis.hset("connections:" + connectionId,
            "serverId", serverId,
            "userId", userId,
            "connectedAt", System.currentTimeMillis()
        );
        redis.sadd("servers:" + serverId + ":connections", connectionId);
    }

    public String getServerId(String connectionId) {
        return redis.hget("connections:" + connectionId, "serverId");
    }
}
```

2. **跨服务器消息转发**

```java
// 新增: MessageRouter.java
public class MessageRouter {
    private final RedisClient redis;
    private final WebSocketServer localServer;
    private final Map<String, WebSocketServer> serverPeers;

    public void routeToConnection(String connectionId, Object message) {
        String serverId = redis.get("connections:" + connectionId + ":serverId");

        if (serverId.equals(localServer.getServerId())) {
            // 本地连接，直接发送
            localServer.sendTo(connectionId, message);
        } else {
            // 远程连接，通过消息队列转发
            redis.publish("server:" + serverId + ":messages",
                Map.of("connectionId", connectionId, "message", message));
        }
    }

    public void listenForRemoteMessages() {
        redis.subscribe("server:" + localServer.getServerId() + ":messages",
            (channel, message) -> {
                // 接收来自其他服务器的消息，本地发送
                String connectionId = message.get("connectionId");
                Object payload = message.get("message");
                localServer.sendTo(connectionId, payload);
            });
    }
}
```

3. **WebSocketServer 改造**

```java
public class WebSocketServer {
    private final Map<String, WebSocketConnection> localConnections = new ConcurrentHashMap<>();
    private final ConnectionRegistry connectionRegistry;
    private final MessageRouter messageRouter;

    // 添加连接
    public void addConnection(WebSocketConnection connection) {
        localConnections.put(connection.getConnectionId(), connection);

        // 注册到 Redis
        connectionRegistry.register(
            connection.getConnectionId(),
            serverId,
            (String) connection.getMetadata("userId")
        );
    }

    // 发送消息（支持跨服务器）
    public void sendTo(String connectionId, Object message) {
        messageRouter.routeToConnection(connectionId, message);
    }
}
```

**优势**：
- ✅ 真正的水平扩展
- ✅ 状态共享
- ✅ 跨服务器消息路由
- ✅ 支持服务器动态增减

**技术选型**：
- **状态存储**: Redis Cluster / Memcached
- **消息队列**: Redis Pub/Sub / Kafka / RabbitMQ
- **负载均衡**: Nginx / HAProxy

### 方案 2: 消息总线架构

**架构**：

```
┌──────────────────────┐
│   Message Broker    │  (Kafka/RabbitMQ)
│  (Pub/Sub Model)  │
└──────┬─────┬──────┘
       │     │
   ┌───▼───▼────┐
   │ Server 1     │
   └──────────────┘

   ┌───▼───────┐
   │ Server 2     │
   └──────────────┘
```

**实现**：

```java
// 主题定义
public class Topics {
    public static final String CLIENT_MESSAGES = "client.messages";
    public static final String SERVER_EVENTS = "server.events";
    public static final String SESSION_UPDATES = "session.updates";
}

// 消息生产者
public class MessageProducer {
    public void publish(String topic, Object message) {
        kafkaTemplate.send(topic, message);
    }
}

// 消息消费者
public class MessageConsumer {
    @KafkaListener(topics = "#{@serverEventsTopic}")
    public void handleServerEvent(String message) {
        // 处理其他服务器发送的事件
    }
}
```

### 方案 3: 分布式会话存储

**Session 数据共享**：

```java
// 新增: DistributedSessionStore.java
public class DistributedSessionStore {
    private final RedisClient redis;

    public void create(Session session) {
        // 分布式 Session ID: sessionId = userId:channelType:peerId
        String sessionKey = buildSessionKey(session);
        redis.set(sessionKey, session.toJson());
        redis.sadd("user:" + session.getUserId() + ":sessions", sessionKey);
    }

    public Session get(String sessionId) {
        String json = redis.get(sessionId);
        return Session.fromJson(json);
    }

    public List<Session> getUserSessions(String userId) {
        Set<String> sessionKeys = redis.smembers("user:" + userId + ":sessions");
        return sessionKeys.stream()
            .map(this::get)
            .filter(Objects::nonNull)
            .toList();
    }

    private String buildSessionKey(Session session) {
        return String.format("session:%s:%s:%s",
            session.getUserId(),
            session.getChannelType(),
            session.getPeerId());
    }
}
```

## 完整的水平扩展架构

```
                    ┌─────────────────┐
                    │  Nginx/HAProxy │  ← 负载均衡
                    │  (WS Upgrade)  │
                    └────────┬────────┘
                             │
              ┌────────────┼────────────┐
              │            │            │
         ┌────▼─────┐   ┌────▼─────┐   ┌────▼─────┐
         │ Server 1  │   │ Server 2  │   │ Server 3  │
         └────┬─────┘   └────┬─────┘   └────┬─────┘
              │                │                │
              └────────┬───────┴────────┬────┘
                       │                │
                       │     ┌─────────▼─────┐
                       │     │ Redis Cluster │  ← 连接/会话存储
                       │     │ Pub/Sub       │
                       │     └───────────────┘
                       │
                       │     ┌─────────▼─────┐
                       │     │  Kafka/RabbitMQ │  ← 消息总线
                       │     └───────────────┘
                       │
                       │     ┌─────────▼─────┐
                       │     │ External APIs   │  ← 外部服务
                       │     │ (AI, Email)   │
                       │     └───────────────┘
```

## 实现优先级

### 阶段 1: 基础状态共享（MVP）
- [ ] Redis 连接注册
- [ ] Redis 会话存储
- [ ] 跨服务器消息查找

### 阶段 2: 消息路由
- [ ] Redis Pub/Sub 消息转发
- [ ] 本地/远程连接识别
- [ ] 消息去重

### 阶段 3: 高级功能
- [ ] Kafka 集成
- [ ] 分布式锁
- [ ] 会话迁移
- [ ] 服务器故障转移

## 技术选型建议

| 功能 | 方案 | 优点 | 缺点 |
|-----|------|------|------|
| 状态存储 | Redis Cluster | 高性能、支持 Pub/Sub | 需要额外维护 |
| 消息队列 | Kafka | 高吞吐、持久化 | 复杂度高 |
| 消息队列 | RabbitMQ | 易用、管理好 | 性能略低 |
| 负载均衡 | Nginx | 成熟、高性能 | 配置复杂 |
| 服务发现 | Consul/ZooKeeper | 动态注册 | 额外组件 |

## 总结

**当前状态**: 仅支持垂直扩展，不支持水平扩展

**改进后**: 完整的水平扩展能力
- 多服务器实例
- 状态共享
- 跨服务器通信
- 弹性伸缩

**建议**:
1. 先实现 Redis 状态共享（快速见效）
2. 逐步增加消息队列
3. 最后完善服务发现和负载均衡
