package com.monstertamers.outbox;

import java.util.List;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

@AutoConfiguration
@EnableScheduling
@EnableConfigurationProperties(OutboxProperties.class)
public class OutboxAutoConfiguration {

    @Bean
    OutboxService outboxService(JdbcClient jdbcClient, JsonMapper jsonMapper) {

        return new OutboxService(jdbcClient, jsonMapper);
    }

    @Bean
    OutboxRelay outboxRelay(
            JdbcClient jdbcClient,
            TransactionTemplate transactionTemplate,
            OutboxProperties properties,
            JsonMapper jsonMapper,
            List<OutboxHandler<?>> handlers
    ) {

        return new OutboxRelay(jdbcClient, transactionTemplate, properties, jsonMapper, handlers);
    }
}
