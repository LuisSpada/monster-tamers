package com.monstertamers.gateway.audit;

import com.monstertamers.contracts.audit.AuditOutcome;
import com.monstertamers.contracts.audit.SecurityAuditLogger;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Reactive filter that propagates X-Correlation-Id and emits a structured
 * security audit record for every non-health request passing through the gateway.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class GatewayAuditFilter implements WebFilter {

    private static final String HEALTH_PATH = "/actuator/health";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final Pattern SAFE_CORRELATION_ID = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");
    private static final Pattern JWT_SUB_CLAIM = Pattern.compile("\"sub\"\\s*:\\s*\"([^\"]{1,64})\"");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String path = exchange.getRequest().getURI().getPath();
        if (isHealthCheck(path)) {
            return chain.filter(exchange);
        }

        String correlationId = resolveCorrelationId(exchange.getRequest().getHeaders());
        ServerHttpRequest mutatedRequest = exchange.getRequest().mutate()
                .header(SecurityAuditLogger.CORRELATION_ID_HEADER, correlationId)
                .build();
        ServerWebExchange mutatedExchange = exchange.mutate().request(mutatedRequest).build();
        mutatedExchange.getResponse().getHeaders()
                .set(SecurityAuditLogger.CORRELATION_ID_HEADER, correlationId);

        String method = mutatedRequest.getMethod().name();
        String authorizationHeader = mutatedRequest.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);

        return chain.filter(mutatedExchange)
                .doFinally(signalType -> {
                    HttpStatusCode statusCode = mutatedExchange.getResponse().getStatusCode();
                    int status = statusCode != null ? statusCode.value() : 500;
                    AuditOutcome outcome = mapOutcome(status);
                    String actor = status == 401 ? "-" : extractSubject(authorizationHeader);

                    Map<String, Object> facts = new LinkedHashMap<>();
                    facts.put("method", method);
                    facts.put("status", status);

                    SecurityAuditLogger.audit(
                            "request",
                            outcome,
                            actor,
                            path,
                            correlationId,
                            facts
                    );
                });
    }

    private static boolean isHealthCheck(String path) {
        return path != null && (path.equals(HEALTH_PATH) || path.startsWith(HEALTH_PATH + "/"));
    }

    private static String resolveCorrelationId(HttpHeaders headers) {
        String incoming = headers.getFirst(SecurityAuditLogger.CORRELATION_ID_HEADER);
        if (incoming != null && SAFE_CORRELATION_ID.matcher(incoming.trim()).matches()) {
            return incoming.trim();
        }
        return UUID.randomUUID().toString();
    }

    private static AuditOutcome mapOutcome(int status) {
        if (status < 400) {
            return AuditOutcome.SUCCESS;
        }
        if (status == 401 || status == 403) {
            return AuditOutcome.DENIED;
        }
        return AuditOutcome.FAILURE;
    }

    private static String extractSubject(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith(BEARER_PREFIX)) {
            return "-";
        }
        String token = authorizationHeader.substring(BEARER_PREFIX.length()).trim();
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return "-";
        }
        try {
            byte[] decoded = Base64.getUrlDecoder().decode(parts[1]);
            String payload = new String(decoded, StandardCharsets.UTF_8);
            Matcher matcher = JWT_SUB_CLAIM.matcher(payload);
            return matcher.find() ? matcher.group(1) : "-";
        } catch (IllegalArgumentException ignored) {
            return "-";
        }
    }
}