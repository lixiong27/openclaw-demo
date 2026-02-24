package com.openclaw.gateway.auth;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/**
 * 认证服务测试
 */
class AuthServiceTest {

    @Test
    void testNoneMode_AuthAlwaysSuccess() {
        AuthService authService = new AuthService(AuthMode.NONE, null);

        AuthResult result = authService.authenticate(null);
        assertTrue(result instanceof AuthResult.Success);

        result = authService.authenticate("some-token");
        assertTrue(result instanceof AuthResult.Success);
    }

    @Test
    void testTokenMode_WithValidToken_Success() {
        AuthService authService = new AuthService(AuthMode.TOKEN, "valid-token");

        AuthResult result = authService.authenticate("valid-token");
        assertTrue(result instanceof AuthResult.Success);
    }

    @Test
    void testTokenMode_WithInvalidToken_Failure() {
        AuthService authService = new AuthService(AuthMode.TOKEN, "valid-token");

        AuthResult result = authService.authenticate("invalid-token");
        assertTrue(result instanceof AuthResult.Failure);
        assertEquals("INVALID_TOKEN", ((AuthResult.Failure) result).getCode());
    }

    @Test
    void testTokenMode_WithNullToken_Failure() {
        AuthService authService = new AuthService(AuthMode.TOKEN, "valid-token");

        AuthResult result = authService.authenticate(null);
        assertTrue(result instanceof AuthResult.Failure);
        assertEquals("AUTH_REQUIRED", ((AuthResult.Failure) result).getCode());
    }

    @Test
    void testConstantTimeEquals() {
        AuthService authService = new AuthService(AuthMode.TOKEN, "secret123");

        // 相同字符串应该相等
        assertTrue(authService.constantTimeEquals("secret123", "secret123"));

        // 不同字符串不相等
        assertFalse(authService.constantTimeEquals("secret123", "secret124"));

        // 长度不同不相等
        assertFalse(authService.constantTimeEquals("abc", "abcd"));

        // null 处理
        assertTrue(authService.constantTimeEquals(null, null));
        assertFalse(authService.constantTimeEquals("abc", null));
    }
}