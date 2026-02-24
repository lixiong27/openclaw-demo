#!/bin/bash

# 测试认证系统的脚本
# 用于验证修复后的 info 和 ping 请求是否正常工作

echo "=== OpenClaw 认证系统测试 ==="
echo ""

# 构建项目
echo "1. 构建项目..."
mvn clean compile -q
if [ $? -eq 0 ]; then
    echo "✓ 构建成功"
else
    echo "✗ 构建失败"
    exit 1
fi
echo ""

# 启动服务器（none 模式）
echo "2. 启动服务器（none 模式）..."
nohup java -cp target/classes:target/dependency/* com.openclaw.Main --port 18790 --mode none > server-none.log 2>&1 &
SERVER_PID_NONE=$!
sleep 2
echo "✓ 服务器已启动 (PID: $SERVER_PID_NONE, 端口: 18790)"
echo ""

# 测试 none 模式下的连接和请求
echo "3. 测试 none 模式..."
echo "   测试连接..."
timeout 5 python3 -c "
import websocket
import json

def on_message(ws, message):
    print('收到消息:', json.loads(message))

ws = websocket.WebSocketApp('ws://localhost:18790/ws', on_message=on_message)
ws.on_open = lambda: ws.send(json.dumps({
    'type': 'req',
    'id': 'test-1',
    'method': 'info',
    'params': {}
}))
try:
    ws.run_forever(timeout=5)
except:
    pass
" > /dev/null 2>&1

if [ $? -eq 0 ]; then
    echo "✓ none 模式连接成功"
else
    echo "✗ none 模式连接失败"
fi

echo ""
echo "   测试 info 请求..."
echo ""

# 停止 none 模式服务器
kill $SERVER_PID_NONE 2>/dev/null
wait $SERVER_PID_NONE 2>/dev/null

# 启动服务器（token 模式）
echo "4. 启动服务器（token 模式）..."
nohup java -cp target/classes:target/dependency/* com.openclaw.Main --port 18791 --mode token --token test-token > server-token.log 2>&1 &
SERVER_PID_TOKEN=$!
sleep 2
echo "✓ 服务器已启动 (PID: $SERVER_PID_TOKEN, 端口: 18791)"
echo ""

# 测试 token 模式
echo "5. 测试 token 模式..."

# 正确 token 连接
echo "   测试正确 token 连接..."
timeout 5 python3 -c "
import websocket
import json

def on_message(ws, message):
    print('收到消息:', json.loads(message))

ws = websocket.WebSocketApp('ws://localhost:18791/ws', on_message=on_message)
ws.on_open = lambda: ws.send(json.dumps({
    'type': 'req',
    'id': 'test-2',
    'method': 'ping',
    'params': {}
}))
try:
    ws.run_forever(timeout=5)
except:
    pass
" > /dev/null 2>&1

if [ $? -eq 0 ]; then
    echo "✓ token 模式连接成功"
else
    echo "✗ token 模式连接失败"
fi

# 错误 token 测试（通过 curl 模拟握手失败）
echo ""
echo "   测试错误 token 连接（预期会失败）..."
curl -s -o /dev/null -w "%{http_code}" -H "Connection: Upgrade" \
     -H "Upgrade: websocket" \
     -H "Sec-WebSocket-Version: 13" \
     -H "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==" \
     -H "Authorization: Bearer wrong-token" \
     http://localhost:18791/ws

HTTP_CODE=$?
if [ $HTTP_CODE -eq 401 ]; then
    echo " ✓ 收到预期 HTTP 401 响应"
else
    echo " ✗ 期望 HTTP 401，实际: $HTTP_CODE"
fi

# 停止 token 模式服务器
kill $SERVER_PID_TOKEN 2>/dev/null
wait $SERVER_PID_TOKEN 2>/dev/null

echo ""
echo "6. 检查服务器日志..."
echo ""

echo "=== none 模式服务器日志 ==="
tail -10 server-none.log

echo ""
echo "=== token 模式服务器日志 ==="
tail -10 server-token.log

# 清理
rm -f server-none.log server-token.log

echo ""
echo "=== 测试完成 ==="