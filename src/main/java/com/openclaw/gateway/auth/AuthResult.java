package com.openclaw.gateway.auth;

/**
 * 认证结果
 *
 * 使用 sealed interface 确保认证结果类型安全，
 * 只能是 Success 或 Failure，不能被第三方扩展。
 *
 * @see AuthService
 */
public sealed interface AuthResult {

    /**
     * 认证成功
     */
    record Success() implements AuthResult {
    }

    /**
     * 认证失败
     *
     * @param code 错误码
     * @param message 错误描述
     */
    record Failure(
        String code,
        String message
    ) implements AuthResult {
    }

    /**
     * 创建失败结果
     *
     * @param code 错误码
     * @param message 错误描述
     * @return Failure 实例
     */
    static AuthResult failure(String code, String message) {
        return new Failure(code, message);
    }

    /**
     * 创建成功结果
     *
     * @return Success 实例
     */
    static AuthResult success() {
        return new Success();
    }
}
