# Netty 深度原理详解 - 面试向

## 目录

1. [核心概念](#核心概念)
2. [Reactor 模型和 EventLoop](#reactor-模型和-eventloop)
3. [Channel 和 ChannelPipeline](#channel-和-channelpipeline)
4. [ByteBuf 内存管理](#bytebuf-内存管理)
5. [Handler 链式处理](#handler-链式处理)
6. [编解码器原理](#编解码器原理)
7. [WebSocket 升级过程](#websocket-升级过程)
8. [面试常见问题](#面试常见问题)

---

## 核心概念

### Netty 是什么？

Netty 是一个基于 Java NIO 的**异步事件驱动网络应用框架**。

**核心特性**：
- **异步非阻塞**：基于 Java NIO（Selector）
- **事件驱动**：Reactor 模式
- **高性能**：零拷贝、内存池、线程模型优化
- **可扩展**：灵活的 Pipeline 架构

### Netty vs 传统 BIO

```
传统 BIO (Blocking I/O):
┌──────────────┐
│  Thread Pool  │  ← 每个连接一个线程
│  ┌────┬────┐  │
│  │C1  │C2  │  │
│  └────┴────┘  │
└──────────────┘
问题：线程数 = 连接数，高并发下线程爆炸

Netty NIO (Non-blocking I/O):
┌──────────────┐
│  Boss Group  │  ← 接受连接 (少量线程)
│  └─────┬────┘
│        │
│  ┌────▼─────────────────┐
│  │  Worker Group      │  ← 处理 I/O (少量线程，多连接)
│  │  ┌─────┬─────┐   │
│  │  │E1   │E2   │   │
│  │  └─────┴─────┘   │
│  └───────────────────┘
│        │
│  ┌────▼─────────────────┐
│  │  Task Queue       │  ← 异步任务队列
│  └───────────────────┘
└──────────────┘
优势：少量线程处理大量连接
```

---

## Reactor 模型和 EventLoop

### Reactor 模式

**Reactor 模式**是一种事件驱动设计模式：

```
Events (I/O 事件)
      │
      ↓
┌─────────┐
│ Selector │  ← 等待事件就绪
└────┬────┘
     │
     ├────→ [Accept]  → Boss EventLoop
     ├────→ [Read]    → Worker EventLoop
     ├────→ [Write]   → Worker EventLoop
     └────→ [Connect] → Worker EventLoop
```

### EventLoop 原理

**EventLoop** 是 Reactor 模式的核心组件：

```java
// EventLoop 的本质
public interface EventLoop extends EventExecutorGroup, OrderedEventExecutor {
    /**
     * EventLoop 的核心：无限循环处理事件
     */
    void run();
}

// 实际运行流程
while (!threadShutdown) {
    // 1. 查询 Selector 上就绪的事件
    int readyOps = selector.select(timeoutMillis);

    // 2. 处理就绪事件
    Set<SelectionKey> selectedKeys = selector.selectedKeys();
    for (SelectionKey key : selectedKeys) {
        if (key.isAcceptable()) {
            // 新连接事件
            processNewConnection(key);
        } else if (key.isReadable()) {
            // 可读事件
            processRead(key);
        } else if (key.isWritable()) {
            // 可写事件
            processWrite(key);
        }
    }
}
```

### EventLoopGroup 设计

```java
// Boss EventLoopGroup
bossGroup = new NioEventLoopGroup(1);
// ┌─────────────────┐
// │ EventLoop 1     │  ← 只处理 ServerSocketChannel，接受新连接
// └─────────────────┘

// Worker EventLoopGroup
workerGroup = new NioEventLoopGroup();  // 默认: CPU 核心数 * 2
// ┌─────────────────┐  ┌─────────────────┐
// │ EventLoop 1     │  │ EventLoop 2     │  ← 处理所有 SocketChannel 的 I/O
// └─────────────────┘  └─────────────────┘
```

### Channel 与 EventLoop 的绑定

**重要**：一个 Channel 在其生命周期内始终绑定到同一个 EventLoop

```
Channel 生命周期：
┌─────────────────────────────────────────────────────┐
│ Channel 创建 → 注册到 EventLoop → 活动 → 关闭   │
└─────────────────────────────────────────────────────┘
                      │
                  始终绑定到
                  ↓
            ┌───────────────┐
            │ EventLoop N   │
            └───────────────┘
```

### 线程安全保证

**所有 I/O 操作必须在 EventLoop 线程中执行**

```java
// ✅ 正确：在 EventLoop 线程中执行
eventLoop.execute(() -> {
    channel.writeAndFlush(data);
});

// ❌ 错误：在其他线程直接操作
// new Thread(() -> channel.write(data)).start();  // 线程不安全！
```

**解决方案**：EventLoop 提供安全执行方法

```java
// 方法 1: execute
eventLoop.execute(task);

// 方法 2: schedule
eventLoop.schedule(task, delay, TimeUnit.SECONDS);

// 方法 3: submit (返回 Future)
Future<?> future = eventLoop.submit(task);
```

---

## Channel 和 ChannelPipeline

### Channel 概念

**Channel** 是 Netty 对网络连接的抽象：

```java
public interface Channel extends AttributeMap, ChannelOutboundInvoker {
    /**
     * 每个 Channel 有唯一的 ID
     */
    ChannelId id();

    /**
     * 当前状态：OPEN, CLOSED, ACTIVE
     */
    boolean isActive();

    /**
     * 获取关联的 EventLoop
     */
    EventLoop eventLoop();

    /**
     * 关闭连接
     */
    ChannelFuture close();
}
```

### Channel 类型层次

```
Channel (接口)
    │
    ├── AbstractChannel (抽象类)
    │     │
    │     ├── AbstractNioChannel (NIO 抽象)
    │     │     │
    │     │     ├── NioServerSocketChannel (服务端)
    │     │     │     └── NioSocketChannel (客户端)
    │     │     │
    │     │     └── NioDatagramChannel (UDP)
    │     │
    │     └── LocalChannel (本地通信)
    │
    └── EmbeddedChannel (嵌入式测试)
```

### ChannelPipeline 职责分离

**Pipeline 是 Handler 的链式处理容器**：

```
数据流向：
┌──────────────────────────────────────────────────────────┐
│  入站数据 (从网络进来)                              │
│         │                                              │
│         ▼                                              │
│  ┌────────────────────────────────────────────────┐           │
│  │ ChannelPipeline                             │           │
│  │ ┌──────────┐  ┌──────────┐  ┌──────────┐  │           │
│  │ │Handler 1│  │Handler 2│  │Handler 3│  │           │
│  │ │  Codec   │  │  Log     │  │  Biz     │  │           │
│  │ └─────┬────┘  └─────┬────┘  └─────┬────┘  │           │
│  │       │               │              │         │           │
│  │       ▼               ▼              ▼         │           │
│  │  ┌────────────────────────────────┐          │           │
│  │  │   TailContext (最后一个)     │          │           │
│  │  └────────────────────────────────┘          │           │
│  │                                              │           │
│  └────────────────────────────────────────────────┘           │
│         │                                              │
│         ▼                                              │
│  出站数据 (发送到网络)                             │
└──────────────────────────────────────────────────────────┘
```

### ChannelHandlerContext

**HandlerContext** 是 Handler 和 Pipeline 之间的桥梁：

```java
public interface ChannelHandlerContext extends AttributeMap, ResourceLeakTracker {
    /**
     * 当前 Channel
     */
    Channel channel();

    /**
     * 处理器链中的下一个 Handler
     */
    ChannelHandler handler();

    /**
     * 当前处理器
     */
    ChannelHandlerContext next();

    /**
     * 当前处理器
     */
    ChannelHandlerContext prev();

    /**
     * 向下游传递数据
     */
    ChannelHandlerContext fireChannelRead(Object msg);

    /**
     * 写数据到 Channel（出站）
     */
    ChannelFuture write(Object msg);
}
```

### Handler 类型

```java
// 入站处理器：处理从网络进来的数据
public abstract class SimpleChannelInboundHandler<I> extends ChannelInboundHandlerAdapter<I> {
    @Override
    protected void channelRead0(ChannelHandlerContext ctx, I msg) {
        // 处理入站数据
    }
}

// 出站处理器：处理发送到网络的数据
public abstract class SimpleChannelOutboundHandler<O> extends ChannelOutboundHandlerAdapter<O> {
    @Override
    public void write(ChannelHandlerContext ctx, O msg, ChannelPromise promise) {
        // 处理出站数据
    }
}

// 双向处理器：同时处理入站和出站
public abstract class SimpleChannelInboundHandler<I>
    extends SimpleChannelInboundHandler<I>
    implements ChannelOutboundHandler<O> {
    // 实现 channelRead0 和 write
}
```

### OpenClaw 中的 Pipeline 示例

```java
// openclaw-java-demo 中的 Pipeline
bootstrap.childHandler(new ChannelInitializer<SocketChannel>() {
    @Override
    protected void initChannel(SocketChannel ch) {
        ch.pipeline()
            // 1. HTTP 编解码
            .addLast("httpCodec", new HttpServerCodec())
            // 2. HTTP 消息聚合
            .addLast("httpAggregator", new HttpObjectAggregator(65536))
            // 3. 支持大文件
            .addLast("chunkedWriter", new ChunkedWriteHandler())
            // 4. 处理 HTTP 请求
            .addLast("httpHandler", new DemoHttpHandler(websocketPath))
            // 5. WebSocket 协议升级
            .addLast("wsProtocolHandler", new WebSocketServerProtocolHandler(websocketPath))
            // 6. 帧编解码
            .addLast("frameCodec", new FrameCodec())
            // 7. 业务逻辑处理
            .addLast("frameHandler", new FrameHandler(server));
    }
});
```

---

## ByteBuf 内存管理

### ByteBuf 是什么？

**ByteBuf** 是 Netty 的字节容器，比 Java NIO 的 ByteBuffer 更强大：

```
Java NIO ByteBuffer          Netty ByteBuf
┌──────────────────┐      ┌──────────────────┐
│  position 指针  │      │  readerIndex     │
│  limit 指针    │      │  writerIndex     │
│  capacity        │      │  capacity        │
│  固定大小        │      │  动态扩容        │
└──────────────────┘      └──────────────────┘
问题：
- 读写需 flip()     优势：
- 只能一个指针      - 读写分离
- 固定容量        - 动态扩容
                    - 零拷贝
                    - 内存池
```

### ByteBuf 的三种类型

```java
// 1. 堆内存 Heap ByteBuf
ByteBuf heapBuf = Unpooled.buffer(1024);
// 优点：访问快
// 缺点：GC 压力大

// 2. 直接内存 Direct ByteBuf
ByteBuf directBuf = Unpooled.directBuffer(1024);
// 优点：零拷贝（直接发送到网卡）
// 缺点：分配/释放慢

// 3. 复合内存 Composite ByteBuf
ByteBuf heapBuf1 = Unpooled.buffer(100);
ByteBuf heapBuf2 = Unpooled.buffer(100);
ByteBuf composite = Unpooled.wrappedBuffer(heapBuf1, heapBuf2);
// 优点：逻辑上合并，物理上独立（零拷贝）
```

### ByteBuf 操作

```java
ByteBuf buf = Unpooled.buffer(100);

// 写入数据
buf.writeBytes("Hello".getBytes());
// writerIndex = 5, readerIndex = 0

// 读取数据
byte[] data = new byte[buf.readableBytes()];
buf.readBytes(data);
// writerIndex = 5, readerIndex = 5

// 重新读取（回滚 readerIndex）
buf.readerIndex(0);
// readerIndex = 0

// 切换为只读
ByteBuf readOnly = buf.asReadOnly();

// 释放内存
ReferenceCountUtil.releaseLater(buf);
```

### 内存池 PooledByteBufAllocator

```java
// 创建内存池
ByteBufAllocator allocator = new PooledByteBufAllocator(true);

// 从池中分配
ByteBuf buf = allocator.allocate(1024);

// 释放到池中
buf.release();

// 引用计数
buf.retain();  // 引用计数 +1
buf.release(); // 引用计数 -1，如果为 0 则返回池

// 注意：必须 retain() 如果后续还要使用，否则会内存泄漏
ByteBuf buf1 = allocator.allocate(1024);
ByteBuf buf2 = buf1.retain();  // buf2 引用计数 = 2
buf1.release();  // buf1 引用计数 = 1
buf2.release(); // buf2 引用计数 = 0，返回池
```

### 零拷贝技术

**CompositeByteBuf** 实现逻辑合并，物理零拷贝：

```java
// 传统方式：需要拷贝
byte[] part1 = new byte[100];
byte[] part2 = new byte[100];
byte[] combined = new byte[200];
System.arraycopy(part1, 0, combined, 0, 100);  // 拷贝 100 字节
System.arraycopy(part2, 0, combined, 100, 100); // 拷贝 100 字节

// Netty 零拷贝方式
ByteBuf buf1 = Unpooled.buffer(100);
ByteBuf buf2 = Unpooled.buffer(100);
ByteBuf composite = Unpooled.wrappedBuffer(buf1, buf2);  // 零拷贝！
// composite 包含 buf1 和 buf2 的引用，没有数据拷贝
```

---

## Handler 链式处理

### Handler 接口层次

```
ChannelHandler (标记接口)
    │
    ├── ChannelInboundHandler (入站)
    │     │
    │     └── ChannelInboundHandlerAdapter (简化类)
    │
    ├── ChannelOutboundHandler (出站)
    │     │
    │     └── ChannelOutboundHandlerAdapter (简化类)
    │
    └── SimpleChannelInboundHandler (入站，最常用)
```

### Handler 生命周期

```java
// Handler 生命周期回调顺序
public class MyHandler extends ChannelInboundHandlerAdapter {

    // 1. Handler 添加到 Pipeline
    @Override
    public void handlerAdded(ChannelHandlerContext ctx) {
        System.out.println("Handler added");
    }

    // 2. Channel 注册到 EventLoop
    @Override
    public void channelRegistered(ChannelHandlerContext ctx) {
        System.out.println("Channel registered");
    }

    // 3. Channel 激活（连接建立）
    @Override
    public void channelActive(ChannelHandlerContext ctx) {
        System.out.println("Channel active");
    }

    // 4. 读取数据
    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) {
        System.out.println("Read: " + msg);
        ctx.fireChannelRead(msg);  // 传递给下一个 Handler
    }

    // 5. 读取完成
    @Override
    public void channelReadComplete(ChannelHandlerContext ctx) {
        System.out.println("Read complete");
    }

    // 6. Channel 非活跃
    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        System.out.println("Channel inactive");
    }

    // 7. Channel 从 EventLoop 注销
    @Override
    public void channelUnregistered(ChannelHandlerContext ctx) {
        System.out.println("Channel unregistered");
    }

    // 8. Handler 从 Pipeline 移除
    @Override
    public void handlerRemoved(ChannelHandlerContext ctx) {
        System.out.println("Handler removed");
    }
}
```

### 数据传播机制

```java
// 入站数据传播（从网络进来）
ctx.fireChannelRead(msg);
// ↓ 触发下一个 Handler 的 channelRead()

// 出站数据传播（发送到网络）
ctx.write(msg, promise);
// ↓ 触发前一个 Handler 的 write()

// 自定义事件传播
ctx.fireUserEventTriggered(event);
// ↓ 触发所有 Handler 的 userEventTriggered()
```

### 共享数据：AttributeKey

```java
// 定义 AttributeKey
public static final AttributeKey<WebSocketConnection> CONNECTION_KEY =
    AttributeKey.valueOf("connection");

// 设置值
ctx.channel().attr(CONNECTION_KEY).set(connection);

// 获取值
WebSocketConnection conn = ctx.channel().attr(CONNECTION_KEY).get();
```

---

## 编解码器原理

### 编解码器的作用

**编解码器** 在 Pipeline 中负责类型转换：

```
原始数据流 ──→ 解码器 ──→ Java 对象 ──→ 业务 Handler
                    │
                    ▼
                    编码器
                    │
                    ▼
              Java 对象 ──→ 原始数据流
```

### MessageToMessageDecoder

**将字节流解码为消息对象**：

```java
public class MyDecoder extends ByteToMessageDecoder {

    @Override
    protected void decode(ChannelHandlerContext ctx, ByteBuf in, List<Object> out) {
        // 检查是否有足够的数据
        if (in.readableBytes() < HEADER_LENGTH) {
            return;  // 等待更多数据
        }

        // 读取固定长度的头部
        byte[] header = new byte[HEADER_LENGTH];
        in.readBytes(header);

        // 读取可变长度的体
        int bodyLength = parseLength(header);
        if (in.readableBytes() < bodyLength) {
            return;  // 等待更多数据
        }

        byte[] body = new byte[bodyLength];
        in.readBytes(body);

        // 构造消息对象
        MyMessage message = new MyMessage(header, body);

        // 输出到 Pipeline
        out.add(message);
    }
}
```

### MessageToByteEncoder

**将消息对象编码为字节流**：

```java
public class MyEncoder extends MessageToByteEncoder<MyMessage> {

    @Override
    protected void encode(ChannelHandlerContext ctx, MyMessage msg, ByteBuf out) {
        // 编码头部
        byte[] header = msg.encodeHeader();
        out.writeBytes(header);

        // 编码体
        byte[] body = msg.encodeBody();
        out.writeInt(body.length);  // 写入长度
        out.writeBytes(body);
    }
}
```

### WebSocketServerProtocolHandler 原理

**WebSocket 协议升级流程**：

```
HTTP 请求阶段：
┌──────────────────────────────────────────────────┐
│  Client                    Server           │
│     │                            │          │
│     │  GET /ws HTTP/1.1            │          │
│     │  Host: localhost:18789            │          │
│     │  Upgrade: websocket              │          │
│     │  Connection: Upgrade             │          │
│     │  Sec-WebSocket-Key: dGhl...    │          │
│     │  Sec-WebSocket-Version: 13       │          │
│     └───────────────────────────────>         │          │
│                                    │          │
│  HTTP/1.1 101 Switching Protocols  <─────────│          │
│  Upgrade: websocket                 │          │
│  Connection: Upgrade                │          │
│  Sec-WebSocket-Accept: s3pP...    │          │
└──────────────────────────────────────────────────┘
                                    │
                                    ▼
                          WebSocket 数据传输阶段
```

---

## WebSocket 升级过程

### HTTP 握手过程

```java
// WebSocketServerProtocolHandler 的处理逻辑

@Override
protected void decode(ChannelHandlerContext ctx, WebSocketFrame frame) {
    // WebSocket 帧处理...
}

@Override
protected void decode(ChannelHandlerContext ctx, FullHttpRequest msg) {
    // HTTP 请求处理
    if (!isWebSocketRequest(msg)) {
        return;  // 不是 WebSocket 升级请求
    }

    // 验证握手
    if (!validateHandshake(msg)) {
        sendErrorResponse(ctx);
        return;
    }

    // 发送 101 Switching Protocols 响应
    FullHttpResponse response = new DefaultFullHttpResponse(
        HTTP_1_1,
        SWITCHING_PROTOCOLS,
        Unpooled.EMPTY_BUFFER
    );
    response.headers()
        .set(UPGRADE, WEBSOCKET)
        .set(CONNECTION, UPGRADE)
        .set(SEC_WEBSOCKET_ACCEPT, computeAccept(msg));

    // 移除 HTTP 编解码器，添加 WebSocket 编解码器
    ctx.pipeline().remove(HttpServerCodec.class);
    ctx.pipeline().remove(HttpObjectAggregator.class);
    ctx.pipeline().addLast("wsEncoder", new WebSocket08Encoder(false));
    ctx.pipeline().addLast("wsDecoder", new WebSocket08FrameDecoder(false, false, 8192, true, false, false, false));

    // 发送响应
    ctx.writeAndFlush(response);
}

private String computeAccept(FullHttpRequest req) {
    String key = req.headers().get(SEC_WEBSOCKET_KEY);
    String guid = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    String input = key + guid;
    byte[] hash = MessageDigest.getInstance("SHA-1")
        .digest(input.getBytes(StandardCharsets.US_ASCII));
    return Base64.getEncoder().encodeToString(hash);
}
```

### WebSocket 帧类型

```
WebSocket 帧（RFC 6455）：
┌────────────────────────────────────────────────────┐
│ 0                   1                   2               │
│  FIN                 RSV                opcode          │
├────────────────────────────────────────────────────┤
│  Mask (7)              Payload Length (7)           │
├────────────────────────────────────────────────────┤
│                      Masking Key (0 or 4 bytes)    │
├────────────────────────────────────────────────────┤
│                      Payload Data (variable)         │
└────────────────────────────────────────────────────┘

Opcode 类型：
- 0x0: Continuation Frame
- 0x1: Text Frame
- 0x2: Binary Frame
- 0x8: Close Frame
- 0x9: Ping Frame
- 0xA: Pong Frame
```

---

## 面试常见问题

### Q1: Netty 的线程模型是怎样的？

```
Boss EventLoopGroup (1 个线程，通常 1-2 个)
    ↓ 接受新连接
    分配给 Worker EventLoop

Worker EventLoopGroup (CPU 核心数 * 2 个线程)
    每个 EventLoop:
    - 独立绑定 N 个 Channel
    - 单线程事件循环
    - 处理 I/O 事件和任务

优势：
- 线程数固定，不随连接数增长
- 一个 EventLoop 处理多个连接（通过 Selector）
- 避免线程切换开销
```

### Q2: 什么是零拷贝？

```
传统拷贝：
ByteBuf buf1 = allocator.allocate(100);
ByteBuf buf2 = allocator.allocate(100);
ByteBuf combined = allocator.allocate(200);
combined.writeBytes(buf1, 0, 100);  // 拷贝 100 字节
combined.writeBytes(buf2, 0, 100);  // 拷贝 100 字节

Netty 零拷贝：
ByteBuf buf1 = allocator.allocate(100);
ByteBuf buf2 = allocator.allocate(100);
ByteBuf combined = Unpooled.wrappedBuffer(buf1, buf2);  // 零拷贝
// combined 只保存引用，没有数据拷贝
```

### Q3: ChannelPipeline 是如何工作的？

```
责任链模式：

入站数据流：
┌──────────────────────────────────────────┐
│ Data                                  │
│   ↓                                    │
│ Handler1.read()                         │
│   → ctx.fireChannelRead()                │
│     ↓                                  │
│ Handler2.read()                         │
│   → ctx.fireChannelRead()                │
│     ↓                                  │
│ Handler3.read()                         │
│   → ctx.fireChannelRead()                │
│     ↓                                  │
│ TailContext (丢弃或处理)               │
└──────────────────────────────────────────┘

出站数据流：
┌──────────────────────────────────────────┐
│ ctx.write(data)                        │
│   ↑                                    │
│ Handler3.write()                        │
│   → next.write()                       │
│     ↑                                  │
│ Handler2.write()                        │
│   → next.write()                       │
│     ↑                                  │
│ Handler1.write()                        │
│   → channel.write()                     │
│     ↓                                    │
│ Network                                │
└──────────────────────────────────────────┘
```

### Q4: ByteBuf 和 ByteBuffer 的区别？

```
ByteBuffer (Java NIO):
├─ position: 读写共用的指针
├─ flip(): 切换读写模式（容易忘记）
├─ capacity: 固定
├─ heap/direct: 两种类型
└─ GC 压力大（大量小 buffer）

ByteBuf (Netty):
├─ readerIndex: 读指针
├─ writerIndex: 写指针
├─ mark/reset: 标记和回滚
├─ capacity: 可动态扩容
├─ heap/direct/composite: 多种类型
├─ 引用计数: 避免内存泄漏
├─ 内存池: 复用 ByteBuf，减少分配
└─ 零拷贝: CompositeByteBuf
```

### Q5: 如何避免内存泄漏？

```
引用计数问题：
ByteBuf buf = allocator.allocate(1024);
ctx.write(buf);  // refCount = 1
// ❌ 如果不 release()，内存泄漏！

正确做法：
ByteBuf buf = allocator.allocate(1024);
ctx.write(buf).addListener(future -> {
    if (!future.isSuccess()) {
        // 失败时也要释放
        ReferenceCountUtil.release(buf);
    }
});
ReferenceCountUtil.releaseLater(buf);  // refCount = 0，返回池

最佳实践：
1. 使用 SimpleChannelInboundHandler，自动 release
2. 使用 ReferenceCountUtil 工具类
3. 显式 release() 确保释放
4. 单元测试检查引用计数
```

### Q6: Netty 如何处理高并发？

```
优化策略：

1. EventLoop 模型
   - 少量线程处理大量连接
   - 每个连接绑定到固定的 EventLoop
   - 避免线程切换

2. 内存池
   - PooledByteBufAllocator 复用内存
   - 减少 GC 压力

3. 零拷贝
   - CompositeByteBuf 逻辑合并
   - FileChannel.transferTo() 文件传输

4. TCP 参数优化
   - SO_KEEPALIVE: 保持连接
   - TCP_NODELAY: 禁用 Nagle 算法
   - SO_BACKLOG: 连接队列大小

5. 异步非阻塞
   - 所有 I/O 操作异步
   - 不阻塞 EventLoop 线程
```

### Q7: WebSocketServerProtocolHandler 做了什么？

```
主要功能：

1. HTTP 握手处理
   - 验证 WebSocket 升级请求
   - 检查 Sec-WebSocket-Key/Version
   - 生成 Sec-WebSocket-Accept

2. 协议升级
   - 发送 101 Switching Protocols
   - 移除 HTTP Handler
   - 添加 WebSocket Handler

3. 帧处理
   - 解析 WebSocket 帧（opcode, payload）
   - 处理 ping/pong
   - 处理关闭帧

4. 自动心跳
   - 定期发送 ping 帧
   - 响应客户端 pong 帧
```

### Q8: 如何调试 Netty 应用？

```
1. 启用 LoggingHandler
   pipeline.addLast(new LoggingHandler(LogLevel.INFO));

2. 使用 LeakDetector
   - ResourceLeakDetector: 检测 ByteBuf/Channel 泄漏
   - Level: PARANOID (开发时), SIMPLER (生产时)

3. 关键位置添加断点
   - channelActive(): 连接建立
   - channelRead(): 接收数据
   - exceptionCaught(): 异常处理

4. 监控指标
   - 活跃连接数
   - ByteBuf 分配/释放数
   - EventLoop 任务队列大小
```

### Q9: EventLoop 的任务队列是如何工作的？

```
EventLoop 任务队列：

while (true) {
    // 1. 处理 I/O 事件
    processIOEvents();

    // 2. 处理定时任务
    processScheduledTasks();

    // 3. 处理普通任务
    processTasks();
}

任务类型：

1. 普通任务
   eventLoop.execute(task);
   - 尽快执行（当前或下次循环）

2. 定时任务
   eventLoop.schedule(task, delay, unit);
   - 指定延迟后执行

3. 固定速率任务
   eventLoop.scheduleAtFixedRate(task, delay, period, unit);
   - 固定间隔执行（如心跳）

注意：所有任务都在 EventLoop 线程中执行，线程安全
```

### Q10: ChannelHandlerAdapter 和 SimpleChannelInboundHandler 的区别？

```
ChannelHandlerAdapter:
- 所有方法都是空实现
- 只需要重写需要的方法
- 适用于出站、入站、事件监听

SimpleChannelInboundHandler<I>:
- 实现了 channelRead0()
- 自动处理引用计数（release msg）
- 简化了入站 Handler 的编写

推荐：
- 入站处理 → SimpleChannelInboundHandler
- 出站处理 → ChannelOutboundHandlerAdapter
- 双向处理 → 继承 SimpleChannelInboundHandler + 实现 ChannelOutboundHandler
```

## 总结

### Netty 核心要点

| 概念 | 重要性 | 面试频率 |
|-------|---------|-----------|
| Reactor 模式 | ⭐⭐⭐⭐⭐ | 高 |
| EventLoop 线程模型 | ⭐⭐⭐⭐⭐ | 高 |
| Channel/Pipeline | ⭐⭐⭐⭐⭐ | 高 |
| ByteBuf 内存管理 | ⭐⭐⭐ | 中 |
| Handler 链式处理 | ⭐⭐⭐⭐ | 中 |
| 零拷贝技术 | ⭐⭐⭐ | 中 |
| WebSocket 协议升级 | ⭐⭐ | 中 |

### 学习建议

1. **先理解概念**，再看源码
   - 不需要记住所有 API
   - 理解设计思想更重要

2. **实践为主**
   - 写 demo 验证理解
   - 使用 wireshark 抓包分析

3. **关注常用场景**
   - HTTP 服务器
   - WebSocket 服务器
   - TCP 长连接

4. **阅读官方文档**
   - Netty User Guide (4.x 或 5.x)
   - Javadoc 查看方法说明

### 推荐资源

- [Netty 官方文档](https://netty.io/wiki/user-guide)
- [Netty 源码](https://github.com/netty/netty)
- [WebSocket RFC 6455](https://tools.ietf.org/html/rfc6455)
- [Java NIO 教程](https://docs.oracle.com/javase/tutorial/nio/buffers/)
