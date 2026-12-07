package com.monstertamers.outbox;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@RequiredArgsConstructor
public class OutboxService {

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(String type, Object payload) {

        jdbcClient.sql("""
                        INSERT INTO outbox_message (id, type, payload, attempts, next_attempt_at, created_at)
                        VALUES (:id, :type, :payload, 0, now(), now())
                        """)
                .param("id", UUID.randomUUID())
                .param("type", type)
                .param("payload", jsonMapper.writeValueAsString(payload))
                .update();
    }
}
