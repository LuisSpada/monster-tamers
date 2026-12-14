package com.monstertamers.auth.internal.application;

import com.monstertamers.auth.config.LoginAttemptsProperties;
import com.monstertamers.auth.internal.error.AuthErrorCode;
import com.monstertamers.web.error.ApiException;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.TimeMeter;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LoginAttemptLimiter {

    private final LoginAttemptsProperties properties;
    private final Clock clock;
    private final ConcurrentHashMap<String, BucketEntry> buckets = new ConcurrentHashMap<>();

    public void checkNotBlocked(String email) {
        BucketEntry entry = buckets.get(normalize(email));
        if (entry != null && entry.bucket().getAvailableTokens() <= 0) {
            entry.touch(clock.instant());
            throw new ApiException(AuthErrorCode.TOO_MANY_LOGIN_ATTEMPTS);
        }
    }

    public void recordFailure(String email) {
        String key = normalize(email);
        Instant now = clock.instant();
        BucketEntry existing = buckets.get(key);
        if (existing == null) {
            evictIfNeeded();
            existing = buckets.computeIfAbsent(key, ignored -> new BucketEntry(createBucket(), now));
        }
        existing.touch(now);
        existing.bucket().tryConsume(1);
    }

    public void clear() {
        buckets.clear();
    }

    int trackedBucketCount() {
        return buckets.size();
    }

    private Bucket createBucket() {
        return Bucket.builder()
                .addLimit(limit -> limit
                        .capacity(properties.maxAttempts())
                        .refillGreedy(properties.maxAttempts(), properties.refillDuration()))
                .withCustomTimePrecision(clockTimeMeter())
                .build();
    }

    private TimeMeter clockTimeMeter() {
        return new TimeMeter() {
            @Override
            public long currentTimeNanos() {
                Instant now = clock.instant();
                return now.getEpochSecond() * 1_000_000_000L + now.getNano();
            }

            @Override
            public boolean isWallClockBased() {
                return true;
            }
        };
    }

    private void evictIfNeeded() {
        int maxBuckets = Math.max(1, properties.maxBuckets());
        if (buckets.size() < maxBuckets) {
            return;
        }
        buckets.entrySet().removeIf(
                entry -> entry.getValue().bucket().getAvailableTokens() >= properties.maxAttempts()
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

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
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