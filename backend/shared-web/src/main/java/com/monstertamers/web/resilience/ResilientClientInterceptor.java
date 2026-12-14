package com.monstertamers.web.resilience;

import com.monstertamers.web.error.ApiException;
import com.monstertamers.web.error.CommonErrorCode;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import java.io.IOException;
import java.time.Duration;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;

/**
 * Protects outgoing RestClient calls with a per-service Resilience4j circuit breaker
 * and a single transient retry for idempotent HTTP methods.
 */
public class ResilientClientInterceptor implements ClientHttpRequestInterceptor {

    private static final Logger log = LoggerFactory.getLogger(ResilientClientInterceptor.class);

    private static final int DEFAULT_SLIDING_WINDOW_SIZE = 10;
    private static final int DEFAULT_MINIMUM_CALLS = 5;
    private static final float DEFAULT_FAILURE_RATE_THRESHOLD = 50.0f;
    private static final int DEFAULT_PERMITTED_HALF_OPEN_CALLS = 3;
    private static final Duration DEFAULT_WAIT_DURATION_OPEN = Duration.ofSeconds(15);
    private static final int DEFAULT_IDEMPOTENT_MAX_ATTEMPTS = 2;
    private static final Duration DEFAULT_RETRY_BACKOFF = Duration.ofMillis(100);

    private static final Set<HttpMethod> IDEMPOTENT_METHODS = Set.of(
            HttpMethod.GET,
            HttpMethod.HEAD,
            HttpMethod.OPTIONS,
            HttpMethod.PUT
    );

    private final CircuitBreaker circuitBreaker;
    private final int idempotentMaxAttempts;
    private final Duration retryBackoff;

    public static ResilientClientInterceptor forService(String serviceName) {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowSize(DEFAULT_SLIDING_WINDOW_SIZE)
                .minimumNumberOfCalls(DEFAULT_MINIMUM_CALLS)
                .failureRateThreshold(DEFAULT_FAILURE_RATE_THRESHOLD)
                .waitDurationInOpenState(DEFAULT_WAIT_DURATION_OPEN)
                .permittedNumberOfCallsInHalfOpenState(DEFAULT_PERMITTED_HALF_OPEN_CALLS)
                .recordExceptions(IOException.class)
                .recordResult(ResilientClientInterceptor::isServerError)
                .build();
        return new ResilientClientInterceptor(
                CircuitBreaker.of(serviceName, config),
                DEFAULT_IDEMPOTENT_MAX_ATTEMPTS,
                DEFAULT_RETRY_BACKOFF
        );
    }

    ResilientClientInterceptor(
            CircuitBreaker circuitBreaker,
            int idempotentMaxAttempts,
            Duration retryBackoff
    ) {
        this.circuitBreaker = circuitBreaker;
        this.idempotentMaxAttempts = Math.max(1, idempotentMaxAttempts);
        this.retryBackoff = retryBackoff;
    }

    @Override
    public ClientHttpResponse intercept(
            HttpRequest request,
            byte[] body,
            ClientHttpRequestExecution execution
    ) throws IOException {
        int maxAttempts = isIdempotent(request.getMethod()) ? idempotentMaxAttempts : 1;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                ClientHttpResponse response = executeWithCircuitBreaker(request, body, execution);
                if (attempt < maxAttempts && isServerError(response)) {
                    log.warn("Transient {} from {} on {} {}, retrying ({}/{})",
                            response.getStatusCode().value(),
                            circuitBreaker.getName(),
                            request.getMethod(),
                            request.getURI().getPath(),
                            attempt,
                            maxAttempts);
                    response.close();
                    sleepBackoff();
                    continue;
                }
                return response;
            } catch (IOException ex) {
                if (attempt < maxAttempts) {
                    log.warn("I/O error calling {} on {} {}, retrying ({}/{})",
                            circuitBreaker.getName(),
                            request.getMethod(),
                            request.getURI().getPath(),
                            attempt,
                            maxAttempts);
                    sleepBackoff();
                    continue;
                }
                throw ex;
            }
        }
        throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
    }

    private ClientHttpResponse executeWithCircuitBreaker(
            HttpRequest request,
            byte[] body,
            ClientHttpRequestExecution execution
    ) throws IOException {
        try {
            return circuitBreaker.executeCheckedSupplier(() -> execution.execute(request, body));
        } catch (CallNotPermittedException ex) {
            log.warn("Circuit breaker '{}' is OPEN; fast-failing {} {}",
                    circuitBreaker.getName(),
                    request.getMethod(),
                    request.getURI().getPath());
            throw new ApiException(CommonErrorCode.SERVICE_UNAVAILABLE);
        } catch (IOException | RuntimeException ex) {
            throw ex;
        } catch (Throwable ex) {
            throw new IOException("Unexpected error executing resilient HTTP request", ex);
        }
    }

    private static boolean isIdempotent(HttpMethod method) {
        return method != null && IDEMPOTENT_METHODS.contains(method);
    }

    private static boolean isServerError(Object result) {
        if (!(result instanceof ClientHttpResponse response)) {
            return false;
        }
        try {
            return response.getStatusCode().is5xxServerError();
        } catch (IOException ex) {
            return true;
        }
    }

    private void sleepBackoff() throws IOException {
        if (retryBackoff.isZero() || retryBackoff.isNegative()) {
            return;
        }
        try {
            Thread.sleep(retryBackoff);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Retry interrupted while waiting to call " + circuitBreaker.getName(), ex);
        }
    }
}