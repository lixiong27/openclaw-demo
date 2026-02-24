package com.openclaw.gateway.auth;

/**
 * 认证结果
 *
 * 使用抽象类确保认证结果类型安全，
 * 只能是 Success 或 Failure，不能被第三方扩展。
 *
 * @see AuthService
 */
public abstract class AuthResult {

    /**
     * 认证成功
     */
    public static final class Success extends AuthResult {
        private Success() {}
    }

    /**
     * 认证失败
     */
    public static final class Failure extends AuthResult {
        private final String code;
        private final String message;

        public Failure(String code, String message) {
            this.code = code;
            this.message = message;
        }

        public String getCode() {
            return code;
        }

        public String getMessage() {
            return message;
        }
    }

    /**
     * 创建失败结果
     *
     * @param code 错误码
     * @param message 错误描述
     * @return Failure 实例
     */
    public static AuthResult failure(String code, String message) {
        return new Failure(code, message);
    }

    /**
     * 创建成功结果
     *
     * @return Success 实例
     */
    public static AuthResult success() {
        return new Success();
    }
}