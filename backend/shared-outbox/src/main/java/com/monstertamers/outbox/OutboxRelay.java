package com.monstertamers.outbox;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@Slf4j
public class OutboxRelay {

    private final JdbcClient jdbcClient;
    private final TransactionTemplate transactionTemplate;
    private final OutboxProperties properties;
    private final JsonMapper jsonMapper;
    private final Map<String, OutboxHandler<?>> handlers;

    public OutboxRelay(
            JdbcClient jdbcClient,
            TransactionTemplate transactionTemplate,
            OutboxProperties properties,
            JsonMapper jsonMapper,
            List<OutboxHandler<?>> handlers
    ) {

        this.jdbcClient = jdbcClient;
        this.transactionTemplate = transactionTemplate;
        this.properties = properties;
        this.jsonMapper = jsonMapper;
        this.handlers = handlers
                .stream()
                .collect(Collectors.toMap(OutboxHandler::type, Function.identity()));
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-delay:5s}")
    public void relay() {

        for (int i = 0; i < properties.batchSize(); i++) {
            Boolean relayed = transactionTemplate.execute(status -> relayNext());
            if (!Boolean.TRUE.equals(relayed)) {
                break;
            }
        }
    }

    private boolean relayNext() {

        OutboxMessage message = jdbcClient.sql("""
                        SELECT id, type, payload, attempts
                        FROM outbox_message
                        WHERE next_attempt_at <= now()
                        ORDER BY next_attempt_at
                        LIMIT 1
                        FOR UPDATE SKIP LOCKED
                        """)
                .query(OutboxMessage.class)
                .optional()
                .orElse(null);
        if (message == null) {
            return false;
        }

        try {
            handle(handlerFor(message.type()), message.payload());
        } catch (RuntimeException exception) {
            reschedule(message, exception);
            return true;
        }

        jdbcClient.sql("DELETE FROM outbox_message WHERE id = :id")
                .param("id", message.id())
                .update();
        return true;
    }

    private <T> void handle(OutboxHandler<T> handler, String payload) {

        handler.handle(jsonMapper.readValue(payload, handler.payloadType()));
    }

    private OutboxHandler<?> handlerFor(String type) {

        OutboxHandler<?> handler = handlers.get(type);
        if (handler == null) {
            throw new IllegalStateException("No outbox handler for type " + type);
        }
        return handler;
    }

    private void reschedule(OutboxMessage message, RuntimeException exception) {

        int attempts = message.attempts() + 1;
        Duration backoff = backoff(attempts);
        log.warn("Outbox message {} of type {} failed, attempt {}, next in {}",
                message.id(),
                message.type(),
                attempts,
                backoff,
                exception
        );

        jdbcClient.sql("""
                        UPDATE outbox_message
                        SET attempts = :attempts,
                            next_attempt_at = now() + make_interval(secs => :backoffSeconds),
                            last_error = :lastError
                        WHERE id = :id
                        """)
                .param("attempts", attempts)
                .param("backoffSeconds", backoff.toSeconds())
                .param("lastError", String.valueOf(exception.getMessage()))
                .param("id", message.id())
                .update();
    }

    private Duration backoff(int attempts) {

        Duration backoff = properties.initialBackoff().multipliedBy(1L << Math.min(attempts - 1, 20));
        if (backoff.compareTo(properties.maxBackoff()) > 0) {
            return properties.maxBackoff();
        }
        return backoff;
    }

    private record OutboxMessage(UUID id, String type, String payload, int attempts) {
    }
}
