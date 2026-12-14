package com.monstertamers.outbox;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootConfiguration
@EnableAutoConfiguration
class OutboxTestApplication {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {

        return new PostgreSQLContainer("postgres:17-alpine");
    }

    @Bean
    OutboxHandler<Reward> grantRewardHandler() {

        return new OutboxHandler<>() {

            @Override
            public String type() {

                return "GRANT_REWARD";
            }

            @Override
            public Class<Reward> payloadType() {

                return Reward.class;
            }

            @Override
            public void handle(Reward payload) {
            }
        };
    }

    @Bean
    OutboxHandler<Reward> sendReceiptHandler() {

        return new OutboxHandler<>() {

            @Override
            public String type() {

                return "SEND_RECEIPT";
            }

            @Override
            public Class<Reward> payloadType() {

                return Reward.class;
            }

            @Override
            public void handle(Reward payload) {

                throw new IllegalStateException("receipt-service is down");
            }
        };
    }

    record Reward(String item) {
    }
}
