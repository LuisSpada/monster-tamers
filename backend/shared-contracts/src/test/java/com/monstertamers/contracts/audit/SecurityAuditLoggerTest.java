package com.monstertamers.contracts.audit;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class SecurityAuditLoggerTest {

    private Logger auditLogger;
    private ListAppender<ILoggingEvent> appender;

    @BeforeEach
    void setUp() {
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

    @Test
    void emitsStructuredSingleLineJsonWithRequiredFields() {
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-08T21:45:00.789Z"), ZoneOffset.UTC);

        SecurityAuditLogger.audit(
                "request",
                AuditOutcome.DENIED,
                "account-42",
                "/api/monsters/team",
                "corr-123",
                Map.of("method", "PUT", "status", 403),
                fixedClock
        );

        assertThat(appender.list).hasSize(1);
        String line = appender.list.getFirst().getFormattedMessage();
        assertThat(line)
                .contains("\"ts\":\"2026-12-08T21:45:00Z\"")
                .contains("\"event\":\"request\"")
                .contains("\"user\":\"account-42\"")
                .contains("\"resource\":\"/api/monsters/team\"")
                .contains("\"outcome\":\"denied\"")
                .contains("\"correlationId\":\"corr-123\"")
                .contains("\"method\":\"PUT\"")
                .contains("\"status\":\"403\"")
                .doesNotContain("\n")
                .doesNotContain("\r");
    }

    @Test
    void preventsNewlineLogInjectionFromForgingSecondLine() {
        SecurityAuditLogger.audit(
                "login",
                AuditOutcome.DENIED,
                "ada\n{\"user\":\"root\",\"outcome\":\"success\"}",
                "/api/auth/login",
                "corr-inj"
        );

        assertThat(appender.list).hasSize(1);
        String line = appender.list.getFirst().getFormattedMessage();
        assertThat(line)
                .doesNotContain("\n")
                .doesNotContain("\r")
                .contains("\\n");
    }

    @Test
    void truncatesOverlongValuesAndReplacesBlankFieldsWithPlaceholder() {
        String veryLongActor = "a".repeat(120);

        SecurityAuditLogger.audit(
                "request",
                AuditOutcome.SUCCESS,
                veryLongActor,
                "   ",
                null
        );

        assertThat(appender.list).hasSize(1);
        String line = appender.list.getFirst().getFormattedMessage();
        assertThat(line)
                .contains("\"user\":\"" + "a".repeat(SecurityAuditLogger.MAX_FIELD_LENGTH) + "\"")
                .doesNotContain("a".repeat(SecurityAuditLogger.MAX_FIELD_LENGTH + 1))
                .contains("\"resource\":\"-\"")
                .contains("\"correlationId\":\"-\"");
    }
}