package com.monstertamers.auth.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.refresh-token")
public record RefreshTokenProperties(
        Duration ttl,
        Cookie cookie
) {
    public record Cookie(
            String name,
            String path,
            boolean secure,
            String sameSite
    ) {
    }
}