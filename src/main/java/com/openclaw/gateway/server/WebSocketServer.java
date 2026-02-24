package com.openclaw.gateway.server;

import com.openclaw.gateway.auth.AuthMode;
import com.openclaw.gateway.auth.AuthService;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.logging.LogLevel;
import io.netty.handler.logging.LoggingHandler;
import io.netty.handler.stream.ChunkedWriteHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Netty WebSocket 服务器
 *
 * 职责：
 * 1. 启动和关闭服务器
 * 2. 监听指定端口
 * 3. 管理 NioEventLoopGroup 线程
 * 4. 配置 ServerBootstrap
 *
 * Netty Pipeline 配置：
 * <pre>
 * LoggingHandler                 - 详细的 I/O 日志（可选）
 * HttpServerCodec               - HTTP 编解码
 * HttpObjectAggregator          - HTTP 消息聚合（FullHttpRequest）
 * ChunkedWriteHandler           - 支持大文件传输
 * DemoHttpHandler              - 处理 HTTP 请求（返回 demo 页面）
 * WebSocketServerProtocolHandler - WebSocket 协议升级
 * FrameCodec                   - JSON ↔ Frame 对象转换
 * FrameHandler                 - 业务逻辑处理
 * </pre>
 *
 * 使用示例：
 * <pre>
 * WebSocketServer server = new WebSocketServer(18789, AuthMode.NONE);
 * server.start();
 * // ... server is running ...
 * server.stop();
 * </pre>
 */
public class WebSocketServer {

    private static final Logger logger = LoggerFactory.getLogger(WebSocketServer.class);

    private final int port;
    private final String serverId;
    private final String websocketPath;
    private final AuthService authService;  // 新增：认证服务

    private EventLoopGroup bossGroup;
    private EventLoopGroup workerGroup;
    private Channel serverChannel;

    // 管理所有活动连接
    private final Map<String, WebSocketConnection> connections = new ConcurrentHashMap<>();

    /**
     * 创建 WebSocket 服务器（默认端口，默认服务器 ID，none 认证）
     *
     * @param port 监听端口
     */
    public WebSocketServer(int port) {
        this(port, "openclaw-demo", "/ws", AuthMode.NONE, null);
    }

    /**
     * 创建 WebSocket 服务器（指定端口、服务器 ID、认证模式）
     *
     * @param port 监听端口
     * @param serverId 服务器 ID
     * @param websocketPath WebSocket 路径
     * @param authMode 认证模式
     * @param authToken token 模式下的认证令牌
     */
    public WebSocketServer(int port, String serverId, String websocketPath,
                      AuthMode authMode, String authToken) {
        this.port = port;
        this.serverId = serverId;
        this.websocketPath = websocketPath;
        this.authService = new AuthService(authMode, authToken);
    }

    /**
     * 启动服务器
     *
     * @throws Exception 启动失败时抛出异常
     */
    public void start() throws Exception {
        logger.info("Starting WebSocket server on port {} with path '{}', auth: {}",
            port, websocketPath, authService.getAuthMode());

        // 创建 EventLoopGroup
        // bossGroup: 接受新连接
        // workerGroup: 处理已接受的连接的 I/O 操作
        bossGroup = new NioEventLoopGroup(1);
        workerGroup = new NioEventLoopGroup();

        try {
            ServerBootstrap bootstrap = new ServerBootstrap();
            bootstrap.group(bossGroup, workerGroup)
                .channel(NioServerSocketChannel.class)
                .handler(new LoggingHandler(LogLevel.INFO))
                .childHandler(new ChannelInitializer<SocketChannel>() {
                    @Override
                    protected void initChannel(SocketChannel ch) {
                        ch.pipeline()
                            // HTTP 编解码
                            .addLast(new HttpServerCodec())
                            // HTTP 消息聚合（FullHttpRequest）
                            .addLast(new HttpObjectAggregator(65536))
                            // 支持大文件传输
                            .addLast(new ChunkedWriteHandler())
                            // 处理 HTTP 请求（返回 demo 页面）
                            .addLast(new DemoHttpHandler(websocketPath, authService))
                            // WebSocket 协议升级
                            .addLast(new WebSocketServerProtocolHandler(websocketPath, null, true, 8192))
                            // 帧编解码（JSON ↔ Frame 对象）
                            .addLast(new FrameCodec())
                            // 业务逻辑处理
                            .addLast(new FrameHandler(WebSocketServer.this, authService));
                    }
                })
                // 设置 TCP 参数
                .option(ChannelOption.SO_BACKLOG, 128)  // 连接队列大小
                .option(ChannelOption.SO_REUSEADDR, true) // 地址重用
                .childOption(ChannelOption.SO_KEEPALIVE, true) // 保持连接
                .childOption(ChannelOption.TCP_NODELAY, true); // 禁用 Nagle 算法

            // 绑定端口并启动服务器
            serverChannel = bootstrap.bind(port).sync().channel();
            logger.info("WebSocket server started successfully: ws://localhost:{}{}", port, websocketPath);

        } catch (Exception e) {
            logger.error("Failed to start WebSocket server", e);
            shutdown();
            throw e;
        }
    }

    /**
     * 关闭服务器
     */
    public void stop() {
        logger.info("Stopping WebSocket server...");
        shutdown();
    }

    /**
     * 关闭资源
     */
    private void shutdown() {
        try {
            // 关闭所有连接
            connections.values().forEach(WebSocketConnection::close);
            connections.clear();

            // 关闭服务器 Channel
            if (serverChannel != null) {
                serverChannel.close().sync();
            }

            // 关闭 EventLoopGroup
            if (workerGroup != null) {
                workerGroup.shutdownGracefully();
            }
            if (bossGroup != null) {
                bossGroup.shutdownGracefully();
            }

            logger.info("WebSocket server stopped");
        } catch (InterruptedException e) {
            logger.error("Interrupted during shutdown", e);
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 检查服务器是否正在运行
     *
     * @return true 如果服务器正在运行
     */
    public boolean isRunning() {
        return serverChannel != null && serverChannel.isActive();
    }

    /**
     * 添加连接
     *
     * @param connection WebSocket 连接
     */
    public void addConnection(WebSocketConnection connection) {
        connections.put(connection.getConnectionId(), connection);
        logger.info("Connection added: {} (total: {})",
            connection.getConnectionId(), connections.size());
    }

    /**
     * 移除连接
     *
     * @param connection WebSocket 连接
     */
    public void removeConnection(WebSocketConnection connection) {
        connections.remove(connection.getConnectionId());
        logger.info("Connection removed: {} (total: {})",
            connection.getConnectionId(), connections.size());
    }

    /**
     * 获取连接数量
     *
     * @return 活动连接数
     */
    public int getConnectionCount() {
        return connections.size();
    }

    /**
     * 获取服务器 ID
     *
     * @return 服务器 ID
     */
    public String getServerId() {
        return serverId;
    }

    /**
     * 获取监听端口
     *
     * @return 端口
     */
    public int getPort() {
        return port;
    }

    /**
     * 获取认证服务
     *
     * @return AuthService
     */
    public AuthService getAuthService() {
        return authService;
    }
}
