package com.openclaw.gateway.server;

import com.openclaw.core.protocol.Frame;
import io.netty.channel.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WebSocket 连接管理
 *
 * 职责：
 * 1. 封装 Netty Channel
 * 2. 管理连接元数据
 * 3. 发送帧
 * 4. 处理连接状态
 *
 * 使用场景：
 * - 每个新的 WebSocket 连接对应一个 WebSocketConnection 实例
 * - 服务器使用此类跟踪连接状态和客户端信息
 */
public class WebSocketConnection {

    private static final Logger logger = LoggerFactory.getLogger(WebSocketConnection.class);

    private final Channel channel;
    private final String connectionId;
    private final LocalDateTime connectedAt;
    private final Map<String, Object> metadata;

    /**
     * 创建新的连接管理对象
     *
     * @param channel Netty Channel
     */
    public WebSocketConnection(Channel channel) {
        this.channel = channel;
        this.connectionId = generateConnectionId();
        this.connectedAt = LocalDateTime.now();
        this.metadata = new ConcurrentHashMap<>();
    }

    /**
     * 生成唯一的连接 ID
     */
    private static String generateConnectionId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    /**
     * 发送帧到客户端
     *
     * @param frame 要发送的帧
     */
    public void sendFrame(Frame frame) {
        if (!isOpen()) {
            logger.warn("Attempted to send frame to closed connection: {}", connectionId);
            return;
        }

        logger.debug("Sending frame to {}: {}", connectionId, frame.getClass().getSimpleName());
        channel.writeAndFlush(frame);
    }

    /**
     * 关闭连接
     */
    public void close() {
        if (isOpen()) {
            logger.info("Closing connection: {}", connectionId);
            channel.close();
        }
    }

    /**
     * 检查连接是否打开
     *
     * @return true 如果连接打开
     */
    public boolean isOpen() {
        return channel != null && channel.isOpen();
    }

    /**
     * 获取连接 ID
     *
     * @return 连接 ID
     */
    public String getConnectionId() {
        return connectionId;
    }

    /**
     * 获取连接建立时间
     *
     * @return 连接建立时间
     */
    public LocalDateTime getConnectedAt() {
        return connectedAt;
    }

    /**
     * 获取连接元数据
     *
     * 元数据用于存储客户端信息，如：
     * - clientId: 客户端 ID
     * - clientVersion: 客户端版本
     * - clientPlatform: 客户端平台
     * - userId: 用户 ID（认证后）
     *
     * @return 元数据映射
     */
    public Map<String, Object> getMetadata() {
        return metadata;
    }

    /**
     * 设置元数据
     *
     * @param key 元数据键
     * @param value 元数据值
     */
    public void setMetadata(String key, Object value) {
        metadata.put(key, value);
    }

    /**
     * 获取元数据
     *
     * @param key 元数据键
     * @return 元数据值，如果不存在则返回 null
     */
    public Object getMetadata(String key) {
        return metadata.get(key);
    }

    /**
     * 获取 Netty Channel
     *
     * @return Netty Channel
     */
    public Channel getChannel() {
        return channel;
    }

    @Override
    public String toString() {
        return "WebSocketConnection{" +
            "id='" + connectionId + '\'' +
            ", connectedAt=" + connectedAt +
            ", metadata=" + metadata.keySet() +
            '}';
    }
}
