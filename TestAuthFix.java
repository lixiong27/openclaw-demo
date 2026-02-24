import java.io.*;
import java.net.*;

/**
 * 简单测试认证修复是否生效
 */
public class TestAuthFix {
    public static void main(String[] args) {
        System.out.println("=== OpenClaw 认证修复测试 ===");

        try {
            // 测试 none 模式
            testServer("none", "ws://localhost:18795/ws");

            // 测试 token 模式
            testServer("token", "ws://localhost:18796/ws?token=test-token");

        } catch (Exception e) {
            System.out.println("测试失败: " + e.getMessage());
        }

        System.out.println("测试完成");
    }

    private static void testServer(String mode, String wsUrl) throws Exception {
        System.out.println("\n--- 测试 " + mode + " 模式 ---");
        System.out.println("URL: " + wsUrl);

        // 由于需要真正的 WebSocket 客户端，这里简单检查 HTTP 服务
        String testUrl = wsUrl.replace("/ws", "/demo");
        HttpURLConnection conn = null;

        try {
            URL url = new URL(testUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(5000);

            int responseCode = conn.getResponseCode();
            if (responseCode == 200) {
                System.out.println("✓ HTTP 服务正常响应");

                // 读取响应内容的前 100 字符
                BufferedReader in = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                String inputLine;
                StringBuilder response = new StringBuilder();
                int charsRead = 0;

                while ((inputLine = in.readLine()) != null && charsRead < 100) {
                    response.append(inputLine);
                    charsRead += inputLine.length();
                }
                in.close();

                if (response.toString().contains("OpenClaw") || response.toString().contains("demo")) {
                    System.out.println("✓ 返回了正确的 demo 页面");
                } else {
                    System.out.println("⚠ 返回内容可能不正确");
                }
            } else {
                System.out.println("✗ HTTP 服务返回错误: " + responseCode);
            }

        } catch (SocketTimeoutException e) {
            System.out.println("⚠ 连接超时，服务器可能未启动或端口被占用");
        } catch (Exception e) {
            System.out.println("✗ 连接失败: " + e.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }
}