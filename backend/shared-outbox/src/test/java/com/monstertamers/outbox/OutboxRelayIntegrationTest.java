package com.monstertamers.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.monstertamers.outbox.OutboxTestApplication.Reward;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
class OutboxRelayIntegrationTest {

    @Autowired
    private OutboxRelay outboxRelay;

    @Autowired
    private OutboxService outboxService;

    @Autowired
    private TransactionTemplate transactionTemplate;

    @Autowired
    private JdbcClient jdbcClient;

    @AfterEach
    void cleanUp() {

        jdbcClient.sql("DELETE FROM outbox_message").update();
    }

    @Test
    @DisplayName("relay removes a message once its handler succeeds")
    void relay_handlerSucceeds_succeeds() {

        // given
        transactionTemplate.executeWithoutResult(status -> outboxService.enqueue("GRANT_REWARD", new Reward("egg")));

        // when
        outboxRelay.relay();

        // then
        long messages = jdbcClient.sql("SELECT count(*) FROM outbox_message")
                .query(Long.class)
                .single();
        assertThat(messages).isZero();
    }

    @Test
    @DisplayName("relay keeps a failed message and schedules the next attempt")
    void relay_handlerFails_rescheduled() {

        // given
        transactionTemplate.executeWithoutResult(status -> outboxService.enqueue("SEND_RECEIPT", new Reward("egg")));

        // when
        outboxRelay.relay();

        // then
        FailedMessage message = jdbcClient.sql("SELECT attempts, last_error, next_attempt_at FROM outbox_message")
                .query(FailedMessage.class)
                .single();
        assertThat(message.attempts()).isEqualTo(1);
        assertThat(message.lastError()).isEqualTo("receipt-service is down");
        assertThat(message.nextAttemptAt()).isAfter(OffsetDateTime.now().plusSeconds(30));
    }

    private record FailedMessage(int attempts, String lastError, OffsetDateTime nextAttemptAt) {
    }
}
