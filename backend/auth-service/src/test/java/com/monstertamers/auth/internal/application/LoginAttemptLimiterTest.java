package com.monstertamers.auth.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.monstertamers.auth.config.LoginAttemptsProperties;
import com.monstertamers.web.error.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class LoginAttemptLimiterTest {

    private MutableClock clock;
    private LoginAttemptLimiter limiter;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-03T20:00:00Z"));
        LoginAttemptsProperties properties = new LoginAttemptsProperties(5, Duration.ofMinutes(15), 100);
        limiter = new LoginAttemptLimiter(properties, clock);
    }

    @Test
    void fiveFailuresBlockOnlyThatEmail() {
        for (int i = 0; i < 4; i++) {
            limiter.recordFailure("tamer@example.com");
            assertThatCode(() -> limiter.checkNotBlocked("tamer@example.com"))
                    .doesNotThrowAnyException();
        }

        limiter.recordFailure("TAMER@example.com");

        Throwable thrown = catchThrowable(() -> limiter.checkNotBlocked("tamer@example.com"));
        assertThat(thrown).isInstanceOfSatisfying(ApiException.class, ex -> {
            assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
            assertThat(ex.getBody().getProperties()).containsEntry("code", "auth.too_many_login_attempts");
        });

        assertThatCode(() -> limiter.checkNotBlocked("other@example.com"))
                .doesNotThrowAnyException();
    }

    @Test
    void attemptsRestoreOverRefillWindow() {
        for (int i = 0; i < 5; i++) {
            limiter.recordFailure("tamer@example.com");
        }
        assertThat(catchThrowable(() -> limiter.checkNotBlocked("tamer@example.com")))
                .isInstanceOf(ApiException.class);

        // 5 tokens over 15 minutes = 1 token restored every 3 minutes
        clock.advance(Duration.ofMinutes(3));

                assertThatCode(() -> limiter.checkNotBlocked("tamer@example.com"))
                .doesNotThrowAnyException();
    }

    @Test
    void evictsRefilledBucketsWhenCapacityIsReached() {
        LoginAttemptsProperties smallProperties = new LoginAttemptsProperties(5, Duration.ofMinutes(15), 2);
        LoginAttemptLimiter boundedLimiter = new LoginAttemptLimiter(smallProperties, clock);

        boundedLimiter.recordFailure("one@example.com");
        boundedLimiter.recordFailure("two@example.com");
        assertThat(boundedLimiter.trackedBucketCount()).isEqualTo(2);

        clock.advance(Duration.ofMinutes(15));
        boundedLimiter.recordFailure("three@example.com");

        assertThat(boundedLimiter.trackedBucketCount()).isEqualTo(1);
    }

    @Test
    void boundsMapSizeByEvictingOldestWhenAllBucketsAreActive() {
        LoginAttemptsProperties smallProperties = new LoginAttemptsProperties(5, Duration.ofMinutes(15), 3);
        LoginAttemptLimiter boundedLimiter = new LoginAttemptLimiter(smallProperties, clock);

        for (int i = 1; i <= 5; i++) {
            clock.advance(Duration.ofSeconds(1));
            boundedLimiter.recordFailure("user" + i + "@example.com");
        }

        assertThat(boundedLimiter.trackedBucketCount()).isEqualTo(3);
    }

    private static final class MutableClock extends Clock {

        private final AtomicReference<Instant> current;

        private MutableClock(Instant initial) {
            this.current = new AtomicReference<>(initial);
        }

        void advance(Duration duration) {
            current.updateAndGet(now -> now.plus(duration));
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }
}