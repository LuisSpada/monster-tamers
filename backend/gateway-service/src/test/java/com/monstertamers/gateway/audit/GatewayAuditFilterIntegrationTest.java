package com.monstertamers.gateway.audit;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.monstertamers.contracts.audit.SecurityAuditLogger;
import com.monstertamers.gateway.GatewayServiceApplication;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(
        classes = GatewayServiceApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
class GatewayAuditFilterIntegrationTest {

    private static final AtomicReference<String> RECEIVED_CORRELATION_ID = new AtomicReference<>();
    private static final HttpServer DOWNSTREAM_SERVER = createDownstreamServer();

    @Value("${local.server.port}")
    private int gatewayPort;

    private Logger auditLogger;
    private ListAppender<ILoggingEvent> appender;

    @DynamicPropertySource
    static void gatewayProperties(DynamicPropertyRegistry registry) {
        registry.add(
                "PLAYER_SERVICE_URL",
                () -> "http://127.0.0.1:" + DOWNSTREAM_SERVER.getAddress().getPort()
        );
    }

    @BeforeEach
    void setUp() {
        RECEIVED_CORRELATION_ID.set(null);
        auditLogger = (Logger) LoggerFactory.getLogger(SecurityAuditLogger.LOGGER_NAME);
        appender = new ListAppender<>();
        appender.start();
        auditLogger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        auditLogger.detachAppender(appender);
        appender.stop();
    }

    @AfterAll
    static void stopDownstreamServer() {
        DOWNSTREAM_SERVER.stop(0);
    }

    @Test
    void recordsForbiddenRequestWithActorAndPropagatesCorrelationIdWithoutLeakingToken() {
        String fakeJwt = createUnsignedJwtWithSub("player-77");

        WebTestClient client = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + gatewayPort)
                .build();

        String responseCorrelationId = client.get()
                .uri("/api/players/audit-forbidden")
                .header("Authorization", "Bearer " + fakeJwt)
                .exchange()
                .expectStatus().isForbidden()
                .expectHeader().exists(SecurityAuditLogger.CORRELATION_ID_HEADER)
                .returnResult(String.class)
                .getResponseHeaders()
                .getFirst(SecurityAuditLogger.CORRELATION_ID_HEADER);

        assertThat(responseCorrelationId).isNotBlank();
        assertThat(RECEIVED_CORRELATION_ID.get()).isEqualTo(responseCorrelationId);

        assertThat(appender.list).hasSize(1);
        String line = appender.list.getFirst().getFormattedMessage();
        assertThat(line)
                .contains("\"event\":\"request\"")
                .contains("\"user\":\"player-77\"")
                .contains("\"resource\":\"/api/players/audit-forbidden\"")
                .contains("\"outcome\":\"denied\"")
                .contains("\"status\":\"403\"")
                .contains("\"correlationId\":\"" + responseCorrelationId + "\"")
                .doesNotContain(fakeJwt)
                .doesNotContain("Bearer");
    }

    @Test
    void doesNotTrustSubjectFromRejectedUnauthorizedToken() {
        String forgedJwt = createUnsignedJwtWithSub("spoofed-admin");

        WebTestClient client = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + gatewayPort)
                .build();

        client.get()
                .uri("/api/players/audit-unauthorized")
                .header("Authorization", "Bearer " + forgedJwt)
                .exchange()
                .expectStatus().isUnauthorized();

        assertThat(appender.list).hasSize(1);
        String line = appender.list.getFirst().getFormattedMessage();
        assertThat(line)
                .contains("\"user\":\"-\"")
                .contains("\"outcome\":\"denied\"")
                .contains("\"status\":\"401\"")
                .doesNotContain("spoofed-admin")
                .doesNotContain(forgedJwt);
    }

    @Test
    void skipsActuatorHealthEndpoint() {
        WebTestClient client = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + gatewayPort)
                .build();

        client.get()
                .uri("/actuator/health")
                .exchange()
                .expectStatus().isOk();

        assertThat(appender.list).isEmpty();
    }

    private static String createUnsignedJwtWithSub(String sub) {
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        String header = encoder.encodeToString("{\"alg\":\"HS256\"}".getBytes(StandardCharsets.UTF_8));
        String payload = encoder.encodeToString(("{\"sub\":\"" + sub + "\"}").getBytes(StandardCharsets.UTF_8));
        return header + "." + payload + ".secret-signature-must-never-be-logged";
    }

    private static HttpServer createDownstreamServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

            server.createContext("/api/players/audit-forbidden", exchange -> {
                RECEIVED_CORRELATION_ID.set(
                        exchange.getRequestHeaders().getFirst(SecurityAuditLogger.CORRELATION_ID_HEADER)
                );
                exchange.sendResponseHeaders(403, -1);
                exchange.close();
            });

            server.createContext("/api/players/audit-unauthorized", exchange -> {
                RECEIVED_CORRELATION_ID.set(
                        exchange.getRequestHeaders().getFirst(SecurityAuditLogger.CORRELATION_ID_HEADER)
                );
                exchange.sendResponseHeaders(401, -1);
                exchange.close();
            });

            server.start();
            return server;
        } catch (IOException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }
}