package com.monstertamers.gateway.audit;

import static org.assertj.core.api.Assertions.assertThat;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import com.monstertamers.contracts.audit.SecurityAuditLogger;
import com.monstertamers.gateway.GatewayServiceApplication;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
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

    private static final Duration AUDIT_EVENT_TIMEOUT = Duration.ofSeconds(5);

    private Logger auditLogger;
    private CapturingAuditAppender appender;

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
        appender = new CapturingAuditAppender();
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
    void recordsForbiddenRequestWithActorAndPropagatesCorrelationIdWithoutLeakingToken()
            throws InterruptedException {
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

        ILoggingEvent event = appender.awaitEvent(AUDIT_EVENT_TIMEOUT);
        assertThat(event).isNotNull();
        assertThat(appender.events).isEmpty();
        String line = event.getFormattedMessage();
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
    void doesNotTrustSubjectFromRejectedUnauthorizedToken() throws InterruptedException {
        String forgedJwt = createUnsignedJwtWithSub("spoofed-admin");

        WebTestClient client = WebTestClient.bindToServer()
                .baseUrl("http://127.0.0.1:" + gatewayPort)
                .build();

        client.get()
                .uri("/api/players/audit-unauthorized")
                .header("Authorization", "Bearer " + forgedJwt)
                .exchange()
                .expectStatus().isUnauthorized();

        ILoggingEvent event = appender.awaitEvent(AUDIT_EVENT_TIMEOUT);
        assertThat(event).isNotNull();
        assertThat(appender.events).isEmpty();
        String line = event.getFormattedMessage();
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

        assertThat(appender.events).isEmpty();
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

    private static final class CapturingAuditAppender extends AppenderBase<ILoggingEvent> {

        private final BlockingQueue<ILoggingEvent> events = new LinkedBlockingQueue<>();

        @Override
        protected void append(ILoggingEvent eventObject) {
            events.add(eventObject);
        }

        private ILoggingEvent awaitEvent(Duration timeout) throws InterruptedException {
            return events.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
        }
    }
}