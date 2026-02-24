package com.openclaw.demo;

import com.openclaw.core.protocol.EventFrame;
import com.openclaw.core.protocol.Frame;
import com.openclaw.core.protocol.RequestFrame;
import com.openclaw.core.protocol.ResponseFrame;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.Scanner;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * WebSocket 客户端 Demo
 *
 * 用于测试和验证 WebSocket 服务器的功能。
 *
 * 使用方式：
 * <pre>
 * java com.openclaw.demo.WebSocketClientDemo
 * </pre>
 *
 * 交互命令：
 * - info: 发送 info 请求
 * - ping: 发送 ping 请求
 * - connect: 发送 connect 请求
 * - quit: 退出
 *
 * 注意：需要添加 Java-WebSocket 依赖
 */
public class WebSocketClientDemo {

    private static final String SERVER_URL = "ws://localhost:18789/ws";

    private WebSocketClient client;
    private final Map<Class<?>, Consumer<Frame>> listeners = new ConcurrentHashMap<>();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 启动客户端
     */
    public void connect() throws Exception {
        System.out.println("正在连接到 " + SERVER_URL + "...");

        client = new WebSocketClient(URI.create(SERVER_URL)) {
            @Override
            public void onOpen(ServerHandshake handshake) {
                System.out.println("连接成功!");
                System.out.println("\n可用命令: info, ping, connect, quit");
                System.out.println("----------------------------------------");
            }

            @Override
            public void onMessage(String message) {
                try {
                    JsonNode node = MAPPER.readTree(message);
                    String type = node.get("type").asText();

                    Frame frame = switch (type) {
                        case "req" -> RequestFrame.fromJson(message);
                        case "res" -> ResponseFrame.fromJson(message);
                        case "evt" -> EventFrame.fromJson(message);
                        default -> {
                            System.out.println("未知帧类型: " + type);
                            yield null;
                        }
                    };

                    if (frame != null) {
                        // 通知监听器
                        Consumer<Frame> listener = listeners.get(frame.getClass());
                        if (listener != null) {
                            listener.accept(frame);
                        }
                    }
                } catch (Exception e) {
                    System.out.println("解析消息失败: " + e.getMessage());
                }
            }

            @Override
            public void onClose(int code, String reason, boolean remote) {
                System.out.println("\n连接关闭: " + reason + " (code: " + code + ")");
            }

            @Override
            public void onError(Exception ex) {
                System.err.println("发生错误: " + ex.getMessage());
            }
        };

        client.connect();
        Thread.sleep(1000); // 等待连接建立
    }

    /**
     * 发送帧
     */
    public void sendFrame(Frame frame) {
        if (client != null && client.isOpen()) {
            client.send(frame.toJson());
        } else {
            System.out.println("未连接到服务器");
        }
    }

    /**
     * 注册帧监听器
     */
    public <T extends Frame> void onFrame(Class<T> frameType, Consumer<T> listener) {
        @SuppressWarnings("unchecked")
        Consumer<Frame> wrapped = frame -> listener.accept((T) frame);
        listeners.put(frameType, wrapped);
    }

    /**
     * 关闭连接
     */
    public void close() {
        if (client != null) {
            client.close();
        }
    }

    /**
     * 主入口
     */
    public static void main(String[] args) {
        try {
            WebSocketClientDemo demo = new WebSocketClientDemo();

            // 注册响应监听器
            demo.onFrame(ResponseFrame.class, frame -> {
                System.out.println("\n[响应] id=" + frame.getId());
                if (frame.isSuccess()) {
                    System.out.println("  结果: " + prettyPrint(frame.getResult()));
                } else {
                    System.out.println("  错误: " + frame.getError().getCode() + " - " + frame.getError().getMessage());
                }
                System.out.print("\n> ");
            });

            // 注册事件监听器
            demo.onFrame(EventFrame.class, frame -> {
                System.out.println("\n[事件] " + frame.getEvent());
                if (frame.getData() != null && !frame.getData().isEmpty()) {
                    System.out.println("  数据: " + prettyPrint(frame.getData()));
                }
                System.out.print("\n> ");
            });

            // 连接
            demo.connect();

            // 交互式命令行
            Scanner scanner = new Scanner(System.in);

            while (true) {
                System.out.print("> ");
                String command = scanner.nextLine().trim();

                if (command.isEmpty()) {
                    continue;
                }

                if ("quit".equalsIgnoreCase(command)) {
                    System.out.println("退出...");
                    break;
                }

                // 处理命令
                Frame request = switch (command.toLowerCase()) {
                    case "info" -> RequestFrame.create("info");
                    case "ping" -> RequestFrame.create("ping");
                    case "connect" -> {
                        Map<String, Object> params = new HashMap<>();
                        Map<String, Object> client = new HashMap<>();
                        client.put("id", "cli-demo");
                        client.put("version", "0.1.0");
                        client.put("platform", "java");
                        params.put("minProtocol", 1);
                        params.put("maxProtocol", 1);
                        params.put("client", client);
                        yield RequestFrame.create("connect", params);
                    }
                    default -> {
                        System.out.println("未知命令: " + command);
                        yield null;
                    }
                };

                if (request != null) {
                    demo.sendFrame(request);
                }
            }

            // 关闭连接
            demo.close();

        } catch (Exception e) {
            System.err.println("发生错误: " + e.getMessage());
            e.printStackTrace();
        }
    }

    /**
     * 美化打印对象
     */
    @SuppressWarnings("unchecked")
    private static String prettyPrint(Object obj) {
        if (obj instanceof Map<?, ?> map) {
            StringBuilder sb = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) sb.append(", ");
                first = false;
                sb.append(entry.getKey()).append("=").append(entry.getValue());
            }
            sb.append("}");
            return sb.toString();
        }
        return String.valueOf(obj);
    }
}
