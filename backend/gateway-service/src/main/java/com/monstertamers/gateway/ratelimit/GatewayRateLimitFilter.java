package com.monstertamers.gateway.ratelimit;

import io.github.bucket4j.Bucket;
import io.github.bucket4j.ConsumptionProbe;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Reactive per-IP token-bucket rate limiter protecting all public Gateway routes.
 * Ordered directly after GatewayAuditFilter so 429 rejections are also audited.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class GatewayRateLimitFilter implements WebFilter {

    private static final String HEALTH_PATH = "/actuator/health";
    private static final byte[] RATE_LIMIT_BODY = (
            "{\"type\":\"about:blank\","
                    + "\"title\":\"Too Many Requests\","
                    + "\"status\":429,"
                    + "\"detail\":\"Rate limit exceeded. Please try again later.\","
                    + "\"code\":\"gateway.rate_limit_exceeded\"}"
    ).getBytes(StandardCharsets.UTF_8);

    private final GatewayRateLimitProperties properties;
    private final ConcurrentHashMap<String, BucketEntry> buckets = new ConcurrentHashMap<>();

    public GatewayRateLimitFilter(GatewayRateLimitProperties properties) {
        this.properties = properties;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        if (!properties.enabled()) {
            return chain.filter(exchange);
        }

        String path = exchange.getRequest().getURI().getPath();
        if (isExempt(path, exchange.getRequest().getMethod())) {
            return chain.filter(exchange);
        }

        String clientKey = resolveClientKey(exchange.getRequest().getRemoteAddress());
        BucketEntry entry = getOrCreateBucket(clientKey);
        ConsumptionProbe probe = entry.bucket().tryConsumeAndReturnRemaining(1);

        if (probe.isConsumed()) {
            exchange.getResponse().getHeaders()
                    .set("X-RateLimit-Remaining", String.valueOf(probe.getRemainingTokens()));
            return chain.filter(exchange);
        }

        long retryAfterSeconds = Math.max(1L, TimeUnit.NANOSECONDS.toSeconds(probe.getNanosToWaitForRefill()));
        return writeTooManyRequests(exchange.getResponse(), retryAfterSeconds);
    }

    public void clear() {
        buckets.clear();
    }

    private BucketEntry getOrCreateBucket(String clientKey) {
        Instant now = Instant.now();
        BucketEntry existing = buckets.get(clientKey);
        if (existing == null) {
            evictIfNeeded();
            existing = buckets.computeIfAbsent(clientKey, ignored -> new BucketEntry(createBucket(), now));
        }
        existing.touch(now);
        return existing;
    }

    private Bucket createBucket() {
        int capacity = Math.max(1, properties.capacity());
        Duration refillDuration = properties.refillDuration() != null
                ? properties.refillDuration()
                : Duration.ofMinutes(1);
        return Bucket.builder()
                .addLimit(limit -> limit
                        .capacity(capacity)
                        .refillGreedy(capacity, refillDuration))
                .build();
    }

    private void evictIfNeeded() {
        int maxBuckets = Math.max(1, properties.maxBuckets());
        if (buckets.size() < maxBuckets) {
            return;
        }
        int capacity = Math.max(1, properties.capacity());
        buckets.entrySet().removeIf(
                entry -> entry.getValue().bucket().getAvailableTokens() >= capacity
        );
        while (buckets.size() >= maxBuckets) {
            Map.Entry<String, BucketEntry> oldest = buckets.entrySet().stream()
                    .min(Comparator.comparing(entry -> entry.getValue().lastAccessed()))
                    .orElse(null);
            if (oldest == null) {
                break;
            }
            buckets.remove(oldest.getKey(), oldest.getValue());
        }
    }

    private static Mono<Void> writeTooManyRequests(ServerHttpResponse response, long retryAfterSeconds) {
        response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        response.getHeaders().set(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfterSeconds));
        DataBuffer buffer = response.bufferFactory().wrap(RATE_LIMIT_BODY);
        return response.writeWith(Mono.just(buffer));
    }

    private static boolean isExempt(String path, HttpMethod method) {
        if (method == HttpMethod.OPTIONS) {
            return true;
        }
        return path != null && (path.equals(HEALTH_PATH) || path.startsWith(HEALTH_PATH + "/"));
    }

    private static String resolveClientKey(InetSocketAddress remoteAddress) {
        if (remoteAddress == null) {
            return "unknown";
        }
        if (remoteAddress.getAddress() != null) {
            return remoteAddress.getAddress().getHostAddress();
        }
        return remoteAddress.getHostString();
    }

    private static final class BucketEntry {

        private final Bucket bucket;
        private volatile Instant lastAccessed;

        private BucketEntry(Bucket bucket, Instant lastAccessed) {
            this.bucket = bucket;
            this.lastAccessed = lastAccessed;
        }

        private Bucket bucket() {
            return bucket;
        }

        private Instant lastAccessed() {
            return lastAccessed;
        }

        private void touch(Instant timestamp) {
            this.lastAccessed = timestamp;
        }
    }
}