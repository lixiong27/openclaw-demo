package com.openclaw.gateway.server;

import com.openclaw.gateway.auth.AuthMode;
import com.openclaw.gateway.auth.AuthResult;
import com.openclaw.gateway.auth.AuthService;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 测试认证系统与 info/ping 请求的集成
 */
class FrameHandlerAuthTest {

    @Mock
    private WebSocketServer server;

    @Mock
    private AuthService authService;

    @Mock
    private ChannelHandlerContext ctx;

    @Mock
    private ChannelPipeline pipeline;

    private FrameHandler frameHandler;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        frameHandler = new FrameHandler(server, authService);
    }

    @Test
    void testNoneMode_NoAuthRequired() {
        // 设置为 none 模式
        when(authService.getAuthMode()).thenReturn(AuthMode.NONE);

        // 在 none 模式下，连接应该被认为是已认证的
        assertTrue(frameHandler.isConnectionAuthenticated());
    }

    @Test
    void testTokenMode_WithAuthenticatedConnection() {
        // 设置为 token 模式
        when(authService.getAuthMode()).thenReturn(AuthMode.TOKEN);

        // 模拟已认证的连接
        WebSocketConnection connection = mock(WebSocketConnection.class);
        when(connection.getMetadata("authenticated")).thenReturn(true);
        frameHandler.connection = connection;

        assertTrue(frameHandler.isConnectionAuthenticated());
    }

    @Test
    void testTokenMode_UnauthenticatedConnection() {
        // 设置为 token 模式
        when(authService.getAuthMode()).thenReturn(AuthMode.TOKEN);

        // 模拟未认证的连接
        WebSocketConnection connection = mock(WebSocketConnection.class);
        when(connection.getMetadata("authenticated")).thenReturn(null);
        frameHandler.connection = connection;

        assertFalse(frameHandler.isConnectionAuthenticated());
    }
}