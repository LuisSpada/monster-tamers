package com.monstertamers.gateway.resilience;

import static org.assertj.core.api.Assertions.assertThat;

import com.monstertamers.gateway.GatewayServiceApplication;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(
        classes = GatewayServiceApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
class GatewayCircuitBreakerIntegrationTest {

    private static final AtomicInteger MONSTER_HITS = new AtomicInteger();
    private static final HttpServer DOWNSTREAM_SERVER = createDownstreamServer();

    @Value("${local.server.port}")
    private int gatewayPort;

    @DynamicPropertySource
    static void gatewayProperties(DynamicPropertyRegistry registry) {
        String baseUrl = "http://127.0.0.1:" + DOWNSTREAM_SERVER.getAddress().getPort();
        registry.add("MONSTER_SERVICE_URL", () -> baseUrl);
        registry.add("PLAYER_SERVICE_URL", () -> baseUrl);
        registry.add("app.rate-limit.enabled", () -> "false");
    }

    @BeforeEach
    void resetCounter() {
        MONSTER_HITS.set(0);
    }

    @AfterAll
    static void stopServer() {
        DOWNSTREAM_SERVER.stop(0);
    }

    @Test
    void opensCircuitOnRepeated503AndFastFailsWithProblemDetail() {
        WebTestClient client = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + gatewayPort)
                .build();

        // minimumNumberOfCalls = 5 in GatewayResilienceConfig
        for (int i = 0; i < 5; i++) {
            client.get()
                    .uri("/api/monsters/circuit-test")
                    .exchange()
                    .expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
                    .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        }
        assertThat(MONSTER_HITS.get()).isEqualTo(5);

        // Circuit is now OPEN: POST must also fast-fail with 503 without hitting downstream.
        String body = client.post()
                .uri("/api/monsters/circuit-test")
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.SERVICE_UNAVAILABLE)
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody(String.class)
                .returnResult()
                .getResponseBody();

        assertThat(MONSTER_HITS.get()).isEqualTo(5);
        assertThat(body).contains("SERVICE_UNAVAILABLE");
    }

    @Test
    void passesThrough404WithoutTriggeringFallback() {
        WebTestClient client = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + gatewayPort)
                .build();

        client.get()
                .uri("/api/players/missing")
                .exchange()
                .expectStatus().isNotFound();
    }

    private static HttpServer createDownstreamServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/monsters", exchange -> {
                MONSTER_HITS.incrementAndGet();
                byte[] response = "downstream unavailable".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(503, response.length);
                exchange.getResponseBody().write(response);
                exchange.close();
            });
            server.createContext("/api/players", exchange -> {
                byte[] response = "not found".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(404, response.length);
                exchange.getResponseBody().write(response);
                exchange.close();
            });
            server.start();
            return server;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to start downstream test server", ex);
        }
    }
}