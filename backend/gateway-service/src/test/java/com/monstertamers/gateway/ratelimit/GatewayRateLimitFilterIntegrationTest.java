package com.monstertamers.gateway.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import com.monstertamers.gateway.GatewayServiceApplication;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(
        classes = GatewayServiceApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
class GatewayRateLimitFilterIntegrationTest {

    private static final HttpServer DOWNSTREAM_SERVER = createDownstreamServer();

    @Value("${local.server.port}")
    private int gatewayPort;

    @Autowired
    private GatewayRateLimitFilter rateLimitFilter;

    @DynamicPropertySource
    static void gatewayProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "PLAYER_SERVICE_URL",
                () -> "http://127.0.0.1:" + DOWNSTREAM_SERVER.getAddress().getPort()
        );
        registry.add("app.rate-limit.enabled", () -> "true");
        registry.add("app.rate-limit.capacity", () -> "3");
        registry.add("app.rate-limit.refill-duration", () -> "1m");
        registry.add("app.rate-limit.max-buckets", () -> "100");
    }

    @BeforeEach
    void setUp() {
        rateLimitFilter.clear();
    }

    @AfterAll
    static void stopDownstreamServer() {
        DOWNSTREAM_SERVER.stop(0);
    }

    @Test
    void rejectsRequestsBeyondCapacityWith429AndRetryAfter() {
        WebTestClient client = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + gatewayPort)
                .build();

        for (int i = 0; i < 3; i++) {
            client.get()
                    .uri("/api/players/rate-limit-test")
                    .exchange()
                    .expectStatus().isOk()
                    .expectHeader().exists("X-RateLimit-Remaining");
        }

        String body = client.get()
                .uri("/api/players/rate-limit-test")
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.TOO_MANY_REQUESTS)
                .expectHeader().exists(HttpHeaders.RETRY_AFTER)
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(body)
                .contains("\"status\":429")
                .contains("\"code\":\"gateway.rate_limit_exceeded\"");
    }

    @Test
    void exemptsActuatorHealthFromRateLimiting() {
        WebTestClient client = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + gatewayPort)
                .build();

        for (int i = 0; i < 3; i++) {
            client.get()
                    .uri("/api/players/rate-limit-test")
                    .exchange()
                    .expectStatus().isOk();
        }

        client.get()
                .uri("/api/players/rate-limit-test")
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.TOO_MANY_REQUESTS);

        client.get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus().isOk();
    }

    private static HttpServer createDownstreamServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/players/rate-limit-test", exchange -> {
                byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to start downstream test server", ex);
        }
    }
}