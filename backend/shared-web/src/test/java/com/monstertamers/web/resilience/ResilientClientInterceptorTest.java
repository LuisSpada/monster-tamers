package com.monstertamers.web.resilience;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monstertamers.web.error.ApiException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.mock.http.client.MockClientHttpResponse;

class ResilientClientInterceptorTest {

    private static ResilientClientInterceptor newInterceptor(int minimumCalls) {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowSize(minimumCalls)
                .minimumNumberOfCalls(minimumCalls)
                .failureRateThreshold(50.0f)
                .waitDurationInOpenState(Duration.ofSeconds(30))
                .recordExceptions(IOException.class)
                .recordResult(result -> {
                    if (!(result instanceof ClientHttpResponse response)) {
                        return false;
                    }
                    try {
                        return response.getStatusCode().is5xxServerError();
                    } catch (IOException ex) {
                        return true;
                    }
                })
                .build();
        return new ResilientClientInterceptor(
                CircuitBreaker.of("test-service", config),
                2,
                Duration.ZERO
        );
    }

    @Test
    void retriesIdempotentGetOnTransient503AndClosesFirstResponse() throws IOException {
        ResilientClientInterceptor interceptor = newInterceptor(4);
        AtomicInteger attempts = new AtomicInteger();
        AtomicBoolean firstClosed = new AtomicBoolean();
        MockClientHttpResponse firstResponse = new MockClientHttpResponse(
                "unavailable".getBytes(StandardCharsets.UTF_8),
                HttpStatus.SERVICE_UNAVAILABLE
        ) {
            @Override
            public void close() {
                firstClosed.set(true);
                super.close();
            }
        };
        MockClientHttpRequest request = new MockClientHttpRequest(
                HttpMethod.GET,
                URI.create("https://monster-service:8083/internal/accounts/1/summary")
        );

        ClientHttpResponse response = interceptor.intercept(request, new byte[0], (req, body) -> {
            if (attempts.incrementAndGet() == 1) {
                return firstResponse;
            }
            return new MockClientHttpResponse("ok".getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
        });

        assertThat(attempts.get()).isEqualTo(2);
        assertThat(firstClosed.get()).isTrue();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void retriesIdempotentGetOnTransientIoException() throws IOException {
        ResilientClientInterceptor interceptor = newInterceptor(4);
        AtomicInteger attempts = new AtomicInteger();
        MockClientHttpRequest request = new MockClientHttpRequest(
                HttpMethod.GET,
                URI.create("https://encounter-service:8084/internal/accounts/1/progress-summary")
        );

        ClientHttpResponse response = interceptor.intercept(request, new byte[0], (req, body) -> {
            if (attempts.incrementAndGet() == 1) {
                throw new IOException("connection reset");
            }
            return new MockClientHttpResponse("ok".getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
        });

        assertThat(attempts.get()).isEqualTo(2);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void doesNotRetryNonIdempotentPost() throws IOException {
        ResilientClientInterceptor interceptor = newInterceptor(4);
        AtomicInteger attempts = new AtomicInteger();
        MockClientHttpRequest request = new MockClientHttpRequest(
                HttpMethod.POST,
                URI.create("https://simulator-service:8085/internal/battles")
        );

        ClientHttpResponse response = interceptor.intercept(request, new byte[0], (req, body) -> {
            attempts.incrementAndGet();
            return new MockClientHttpResponse("down".getBytes(StandardCharsets.UTF_8), HttpStatus.SERVICE_UNAVAILABLE);
        });

        assertThat(attempts.get()).isEqualTo(1);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Test
    void client4xxErrorsDoNotRetryAndDoNotTripCircuit() throws IOException {
        ResilientClientInterceptor interceptor = newInterceptor(2);
        AtomicInteger attempts = new AtomicInteger();
        MockClientHttpRequest request = new MockClientHttpRequest(
                HttpMethod.GET,
                URI.create("https://monster-service:8083/internal/accounts/1/summary")
        );

        for (int i = 0; i < 4; i++) {
            ClientHttpResponse response = interceptor.intercept(request, new byte[0], (req, body) -> {
                attempts.incrementAndGet();
                return new MockClientHttpResponse("not found".getBytes(StandardCharsets.UTF_8), HttpStatus.NOT_FOUND);
            });
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        }

        assertThat(attempts.get()).isEqualTo(4);
    }

    @Test
    void opensCircuitAfterRepeatedFailuresAndFastFailsWith503() {
        ResilientClientInterceptor interceptor = newInterceptor(2);
        AtomicInteger downstreamCalls = new AtomicInteger();
        MockClientHttpRequest request = new MockClientHttpRequest(
                HttpMethod.POST,
                URI.create("https://simulator-service:8085/internal/battles")
        );

        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> interceptor.intercept(request, new byte[0], (req, body) -> {
                downstreamCalls.incrementAndGet();
                throw new IOException("connection refused");
            })).isInstanceOf(IOException.class);
        }
        assertThat(downstreamCalls.get()).isEqualTo(2);

        // Circuit is now OPEN: must fast-fail with 503 without calling downstream.
        assertThatThrownBy(() -> interceptor.intercept(request, new byte[0], (req, body) -> {
            downstreamCalls.incrementAndGet();
            return new MockClientHttpResponse("ok".getBytes(StandardCharsets.UTF_8), HttpStatus.OK);
        }))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    ApiException apiEx = (ApiException) ex;
                    assertThat(apiEx.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(apiEx.getBody().getProperties()).containsEntry("code", "common.service_unavailable");
                });

        assertThat(downstreamCalls.get()).isEqualTo(2);
    }
}