package com.monstertamers.contracts.audit;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Emits structured, single-line JSON security audit records to the dedicated "audit" logger.
 * Never pass passwords, tokens, cookies, or raw request bodies to this logger.
 */
public final class SecurityAuditLogger {

    public static final String LOGGER_NAME = "audit";
    public static final String CORRELATION_ID_HEADER = "X-Correlation-Id";
    public static final int MAX_FIELD_LENGTH = 64;

    private static final Logger AUDIT_LOGGER = LoggerFactory.getLogger(LOGGER_NAME);
    private static final String EMPTY_PLACEHOLDER = "-";

    private SecurityAuditLogger() {
    }

    public static void audit(
            String event,
            AuditOutcome outcome,
            String actor,
            String resource,
            String correlationId
    ) {
        audit(event, outcome, actor, resource, correlationId, Collections.emptyMap(), Clock.systemUTC());
    }

    public static void audit(
            String event,
            AuditOutcome outcome,
            String actor,
            String resource,
            String correlationId,
            Map<String, ?> facts
    ) {
        audit(event, outcome, actor, resource, correlationId, facts, Clock.systemUTC());
    }

    static void audit(
            String event,
            AuditOutcome outcome,
            String actor,
            String resource,
            String correlationId,
            Map<String, ?> facts,
            Clock clock
    ) {
        Map<String, String> record = new LinkedHashMap<>();
        record.put("ts", Instant.now(clock).truncatedTo(ChronoUnit.SECONDS).toString());
        record.put("event", sanitize(event));
        record.put("user", sanitize(actor));
        record.put("resource", sanitize(resource));
        record.put("outcome", outcome != null ? outcome.value() : AuditOutcome.FAILURE.value());
        record.put("correlationId", sanitize(correlationId));

        if (facts != null) {
            for (Map.Entry<String, ?> entry : facts.entrySet()) {
                if (entry.getKey() != null && !entry.getKey().isBlank()) {
                    record.put(sanitize(entry.getKey()), sanitize(entry.getValue()));
                }
            }
        }

        AUDIT_LOGGER.info(toJsonLine(record));
    }

    static String sanitize(Object value) {
        if (value == null) {
            return EMPTY_PLACEHOLDER;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return EMPTY_PLACEHOLDER;
        }
        return text.length() > MAX_FIELD_LENGTH ? text.substring(0, MAX_FIELD_LENGTH) : text;
    }

    static String toJsonLine(Map<String, String> fields) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            appendJsonString(sb, entry.getKey());
            sb.append(':');
            appendJsonString(sb, entry.getValue());
        }
        sb.append('}');
        return sb.toString();
    }

    private static void appendJsonString(StringBuilder sb, String value) {
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20 || c > 0x7E) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
    }
}