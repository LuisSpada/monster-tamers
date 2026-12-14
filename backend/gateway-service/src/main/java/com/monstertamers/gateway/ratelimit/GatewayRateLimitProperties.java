package com.monstertamers.gateway.ratelimit;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.rate-limit")
public record GatewayRateLimitProperties(
        boolean enabled,
        int capacity,
        Duration refillDuration,
        int maxBuckets
) {
}