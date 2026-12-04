package com.monstertamers.auth.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.login-attempts")
public record LoginAttemptsProperties(
        int maxAttempts,
        Duration refillDuration,
        int maxBuckets
) {
}