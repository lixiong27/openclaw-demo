package com.openclaw.gateway.auth;

/**
 * 认证模式枚举
 *
 * 定义 Gateway 支持的认证方式。
 *
 * @see AuthService
 */
public enum AuthMode {

    /**
     * Token 认证模式
     *
     * 验证方式：
     * 1. 客户端在 HTTP 握手时通过 Authorization 头提供 token
     * 2. 服务端验证 token 是否匹配配置的令牌
     * 3. 使用时间安全比较防止时序攻击
     *
     * 适用于：生产环境、需要安全控制的场景
     */
    TOKEN,

    /**
     * 无需认证模式
     *
     * 验证方式：
     * 1. 跳过所有认证检查
     * 2. 允许任何客户端连接
     *
     * 适用于：本地开发、调试、可信网络环境
     * 注意：生产环境应谨慎使用
     */
    NONE
}
