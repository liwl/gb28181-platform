package com.gb28181.server.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "gb.auth")
public class AuthProperties {

    /**
     * 是否开启 API Token 鉴权（默认开启，便于直接交付使用）
     */
    private boolean enabled = true;

    /**
     * Token 与审计日志 SM3 签名密钥
     */
    private String secret = "gb28181-audit-auth-sm3-secret-2026";

    /**
     * Token 有效期（小时）
     */
    private long tokenExpireHours = 24;
}
