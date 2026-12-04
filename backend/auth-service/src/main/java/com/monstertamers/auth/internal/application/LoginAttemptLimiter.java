package com.monstertamers.auth.internal.application;

import com.monstertamers.auth.config.LoginAttemptsProperties;
import com.monstertamers.auth.internal.error.AuthErrorCode;
import com.monstertamers.web.error.ApiException;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.TimeMeter;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class LoginAttemptLimiter {

    private final LoginAttemptsProperties properties;
    private final Clock clock;
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<>();

    public void checkNotBlocked(String email) {
        Bucket bucket = buckets.get(normalize(email));
        if (bucket != null && bucket.getAvailableTokens() <= 0) {
            throw new ApiException(AuthErrorCode.TOO_MANY_LOGIN_ATTEMPTS);
        }
    }

    public void recordFailure(String email) {
        String key = normalize(email);
        evictIfNeeded();
        Bucket bucket = buckets.computeIfAbsent(key, ignored -> createBucket());
        bucket.tryConsume(1);
    }

    public void clear() {
        buckets.clear();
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
        if (buckets.size() < properties.maxBuckets()) {
            return;
        }
        buckets.entrySet().removeIf(
                entry -> entry.getValue().getAvailableTokens() >= properties.maxAttempts()
        );
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}