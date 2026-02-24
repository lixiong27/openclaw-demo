package com.openclaw.gateway.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 认证服务
 *
 * 职责：
 * 1. 根据配置的认证模式执行验证
 * 2. Token 验证：时间安全比较（防时序攻击）
 * 3. 提供统一的错误代码和消息
 *
 * @see AuthMode
 * @see AuthResult
 */
public class AuthService {

    private static final Logger logger = LoggerFactory.getLogger(AuthService.class);

    private final AuthMode authMode;
    private final String expectedToken;

    /**
     * 认证错误码
     */
    public static final class Errors {
        /** 未授权（未提供 token 或 token 无效） */
        public static final String UNAUTHORIZED = "UNAUTHORIZED";

        /** Token 无效（不匹配配置的 token） */
        public static final String INVALID_TOKEN = "INVALID_TOKEN";

        /** 需要认证（配置为 token 模式但未提供 token） */
        public static final String AUTH_REQUIRED = "AUTH_REQUIRED";

        /** 内部错误 */
        public static final String INTERNAL_ERROR = "INTERNAL_ERROR";
    }

    /**
     * 创建认证服务
     *
     * @param mode 认证模式
     * @param token token 模式下的预期令牌（none 模式可传 null）
     */
    public AuthService(AuthMode mode, String token) {
        this.authMode = mode;
        this.expectedToken = token;
    }

    /**
     * 验证认证
     *
     * @param providedToken 客户端提供的 token（可为 null）
     * @return 认证结果
     */
    public AuthResult authenticate(String providedToken) {
        return switch (authMode) {
            case NONE -> AuthResult.success();
            case TOKEN -> validateToken(providedToken);
        };
    }

    /**
     * Token 验证
     *
     * 验证逻辑：
     * 1. 检查是否提供了 token
     * 2. 使用时间安全比较验证 token 是否正确
     *
     * @param providedToken 客户端提供的 token
     * @return 认证结果
     */
    private AuthResult validateToken(String providedToken) {
        // 1. 检查是否提供了 token
        if (providedToken == null || providedToken.isEmpty()) {
            logger.warn("Auth failed: no token provided");
            return AuthResult.failure(
                    Errors.AUTH_REQUIRED,
                    "Token is required for authentication"
            );
        }

        // 2. 时间安全比较（防时序攻击 Timing Attack）
        if (!constantTimeEquals(expectedToken, providedToken)) {
            logger.warn("Auth failed: invalid token");
            return AuthResult.failure(
                    Errors.INVALID_TOKEN,
                    "Invalid authentication token"
            );
        }

        // 3. Token 匹配
        logger.debug("Auth success: token validated");
        return AuthResult.success();
    }

    /**
     * 时间安全比较
     *
     * 用于防止时序攻击（Timing Attack）。
     * 无论比较结果如何，都遍历所有字符，不进行短路。
     *
     * 原理：
     * - 正确的 token 匹配时，需要遍历所有字符
     * - 错误的 token 不匹配时，也需要遍历所有字符
     * - 通过这种方式，比较时间与 token 长度成正比，攻击者无法推测
     *
     * @param a 待比较的字符串 a
     * @param b 待比较的字符串 b
     * @return true 如果相等
     */
    private boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) {
            return a == b;
        }

        int result = a.length() ^ b.length();
        int i = a.length();

        // 遍历所有字符，不短路
        while (i-- > 0) {
            // 每次都对两个字符进行异或运算
            if (a.charAt(i) != b.charAt(i)) {
                result |= (a.charAt(i) ^ b.charAt(i)) & 0xFFFF;
            }
        }
        return result == 0;
    }

    /**
     * 获取当前认证模式
     *
     * @return 认证模式
     */
    public AuthMode getAuthMode() {
        return authMode;
    }
}
